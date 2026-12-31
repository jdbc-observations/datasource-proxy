package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.listener.MethodExecutionContext;

import org.jspecify.annotations.Nullable;

import java.io.InputStream;
import java.io.Reader;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.SQLXML;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SimpleTimeZone;
import java.util.TimeZone;
import java.util.UUID;

import static java.lang.Boolean.TRUE;
import static java.lang.String.format;
import static net.ttddyy.dsproxy.internal.Nulls.castToNonNull;

/**
 * Per-{@link ResultSet} row cache for {@link net.ttddyy.dsproxy.ResultSetProxyMode#REPEATABLE_READ}: lets a result
 * set be consumed more than once. Cache hits answer without calling the driver, so they never reach
 * {@link net.ttddyy.dsproxy.JdbcInterceptor}s; first-pass reads delegate through the chain and record what it returns.
 *
 * <p>After {@code beforeFirst()} the cached rows come first, then reading continues from the driver. A replayed getter
 * returns what the same getter returned before; any other getter converts the column's original value.
 *
 * @author Liam Williams
 * @author Réda Housni Alaoui
 * @since 2.0.0
 */
final class RepeatableReadCache {

    private static final Set<String> POSITION_METHODS = Set.of("getRow", "isBeforeFirst", "isAfterLast", "isFirst", "isLast");

    // cursor moves and row modifications (plus "update*") cannot be replayed from the cache
    private static final Set<String> UNSUPPORTED_METHODS = Set.of(
            "absolute", "relative", "previous", "first", "last", "afterLast",
            "insertRow", "refreshRow", "cancelRowUpdates", "moveToInsertRow", "moveToCurrentRow",
            "rowUpdated", "rowInserted", "rowDeleted", "deleteRow");

    // their text is the value itself, or (byte[], LOBs) would copy a large value
    private static final Set<Class<?>> TYPES_WITHOUT_DRIVER_TEXT = Set.of(
            String.class, Integer.class, Long.class, Short.class, Byte.class, BigDecimal.class, BigInteger.class, UUID.class,
            byte[].class, Blob.class, Clob.class, SQLXML.class);

    private static final Set<Integer> BINARY_TYPES = Set.of(Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY, Types.BLOB);

    private static final Object UNREAD = new Object();

    /** A getter call other than {@code getObject(column)}; {@code options} are the arguments after the column. */
    private record TypedRead(int column, String methodName, List<@Nullable Object> options) {
    }

    private static final class Row {
        private final @Nullable Object[] values;  // original values, as getObject(column) returns them; SQLException: unreadable
        private final Map<TypedRead, @Nullable Object> typedValues = new HashMap<>(4);
        private final @Nullable String[] texts;  // the driver's text of values that drivers format differently
        private final @Nullable Timestamp[] timestamps;  // for vendor timestamp types
        private boolean complete;  // all values are cached; the driver is not asked again

        private Row(int columnCount) {
            this.values = new Object[columnCount];
            Arrays.fill(this.values, UNREAD);
            this.texts = new String[columnCount];
            this.timestamps = new Timestamp[columnCount];
        }
    }

    private final ResultSet resultSet;
    private final Map<String, Integer> labelToIndex = new HashMap<>();
    private @Nullable ResultSetMetaData metaData;  // null until first needed
    private @Nullable Boolean @Nullable [] instantColumns;  // see isInstantColumn; one per column, null until the metadata is read
    private final List<Row> rows = new ArrayList<>();

    private int position = -1;  // index of the current row; -1: before first, rows.size(): after last
    private boolean exhausted;  // the driver has no more rows
    private boolean rewound;
    private boolean closed;
    private boolean lastReadFromCache;
    private boolean wasNull;

    RepeatableReadCache(ResultSet resultSet) {
        this.resultSet = resultSet;
    }

    /**
     * Read the metadata when first needed: some drivers return empty generated keys that have none (Oracle).
     */
    private @Nullable Boolean[] instantColumns() throws SQLException {
        if (this.instantColumns == null) {
            ResultSetMetaData metaData = this.resultSet.getMetaData();
            int columnCount = metaData.getColumnCount();
            for (int i = 1; i <= columnCount; i++) {
                this.labelToIndex.putIfAbsent(metaData.getColumnLabel(i).toUpperCase(Locale.ROOT), i);  // JDBC: the first one wins
            }
            this.metaData = metaData;
            this.instantColumns = new Boolean[columnCount];
        }
        return this.instantColumns;
    }

    /**
     * @return number of rows read from the driver so far
     */
    int rowCount() {
        return this.rows.size();
    }

    @Nullable Object handle(ResultSetProxyHandler handler, Method method, @Nullable Object[] args,
                            MethodExecutionContext methodContext) throws Throwable {
        final String methodName = method.getName();
        if (methodName.equals("close")) {
            this.closed = true;
            return handler.proceedExecution(method, this.resultSet, args, methodContext, null);
        }

        if (UNSUPPORTED_METHODS.contains(methodName) || methodName.startsWith("update")) {
            throw new SQLFeatureNotSupportedException(format("Method '%s' is not supported by this proxy", method));
        }

        boolean getter = methodName.startsWith("get") && method.getParameterCount() > 0;
        boolean positionMethod = POSITION_METHODS.contains(methodName);
        boolean fromCache;
        if (getter) {
            fromCache = this.rewound && (currentRow() == null || currentRow().complete);
        } else if (methodName.equals("wasNull")) {
            fromCache = this.lastReadFromCache;
        } else if (methodName.equals("next")) {
            fromCache = this.exhausted || this.position < this.rows.size() - 1;
        } else if (positionMethod) {
            fromCache = this.exhausted || this.position < this.rows.size() - 1;  // else the driver is on the same row
        } else if (methodName.equals("beforeFirst")) {
            fromCache = true;
        } else {
            return handler.proceedExecution(method, this.resultSet, args, methodContext, null);
        }

        if (this.closed) {
            throw new SQLException("Already closed");
        }
        if (methodName.equals("beforeFirst")) {
            completeCurrentRow();
            this.position = -1;
            this.rewound = true;
            return null;
        }
        if (methodName.equals("next")) {
            return fromCache ? nextFromCache() : nextFromDriver(handler, method, args, methodContext);
        }
        if (getter) {
            this.lastReadFromCache = fromCache;
            return fromCache ? getFromCache(method, args) : getFromDriver(handler, method, args, methodContext);
        }
        if (!fromCache) {
            return handler.proceedExecution(method, this.resultSet, args, methodContext, null);
        }
        return positionMethod ? positionFromCache(methodName) : (Object) this.wasNull;
    }

    private @Nullable Row currentRow() {
        return this.position >= 0 && this.position < this.rows.size() ? this.rows.get(this.position) : null;
    }

    private boolean nextFromCache() {
        this.position = Math.min(this.position + 1, this.rows.size());
        return this.position < this.rows.size();
    }

    private @Nullable Object nextFromDriver(ResultSetProxyHandler handler, Method method, @Nullable Object[] args, MethodExecutionContext methodContext) throws Throwable {
        completeCurrentRow();
        Object result = handler.proceedExecution(method, this.resultSet, args, methodContext, null);
        this.position = this.rows.size();
        if (TRUE.equals(result)) {
            this.rows.add(new Row(instantColumns().length));
        } else {
            this.exhausted = true;
        }
        return result;
    }

    private Object positionFromCache(String methodName) {
        int size = this.rows.size();
        return switch (methodName) {
            case "getRow" -> this.position < size ? this.position + 1 : 0;
            case "isBeforeFirst" -> this.position == -1 && size > 0;
            case "isAfterLast" -> this.position == size && size > 0;
            case "isFirst" -> this.position == 0 && size > 0;
            default -> size > 0 && this.position == size - 1; // isLast; a cached row before the driver's row is not the last
        };
    }

    /**
     * Read the original values of the current row that are not cached yet, while the driver is still on the row.
     */
    private void completeCurrentRow() throws SQLException {
        Row row = currentRow();
        if (row == null || row.complete) {
            return;
        }
        for (int i = 1; i <= row.values.length; i++) {
            if (row.values[i - 1] == UNREAD) {
                row.values[i - 1] = readOriginalValue(row, i);
            }
            readDriverForms(row, i);
        }
        row.complete = true;
    }

    /**
     * Read what cannot be derived from the original value: the driver's text, unless it is known to be the value's own,
     * and the {@link Timestamp} of a vendor type.
     */
    private void readDriverForms(Row row, int column) throws SQLException {
        Object value = row.values[column - 1];
        readOtherForms(row, column, value);
        if (value == null || value instanceof SQLException || !isTextInBytes(column, value) && TYPES_WITHOUT_DRIVER_TEXT.stream().anyMatch(type -> type.isInstance(value))) {
            return;
        }
        boolean vendorTimestamp = isVendorTimestamp(value);
        try {
            row.texts[column - 1] = this.resultSet.getString(column);
            if (vendorTimestamp) {
                row.timestamps[column - 1] = this.resultSet.getTimestamp(column);
            }
        } catch (SQLException ex) {
            // converted from the original value instead
        }
        Object timestamp = vendorTimestamp ? row.timestamps[column - 1] : value;
        @Nullable Boolean[] instantColumns = instantColumns();
        if (instantColumns[column - 1] == null && timestamp instanceof Timestamp t && !isInfinite(t)) {
            instantColumns[column - 1] = isInstantColumn(column, t);
        }
    }

    /**
     * Read the forms that Hibernate reads and that only the driver can create.
     */
    private void readOtherForms(Row row, int column, @Nullable Object value) {
        try {
            if (value instanceof UUID) {
                row.typedValues.putIfAbsent(new TypedRead(column, "getBytes", List.of()), this.resultSet.getBytes(column));
            } else if (value instanceof Long && "oid".equals(castToNonNull(this.metaData).getColumnTypeName(column))) {
                // PostgreSQL large object: the value is its id
                row.typedValues.putIfAbsent(new TypedRead(column, "getBlob", List.of()), this.resultSet.getBlob(column));
                row.typedValues.putIfAbsent(new TypedRead(column, "getClob", List.of()), this.resultSet.getClob(column));
            } else if (value != null && isVendorTimestamp(value)) {
                for (Class<?> type : List.of(OffsetDateTime.class, OffsetTime.class)) {  // a Timestamp has no offset
                    row.typedValues.putIfAbsent(new TypedRead(column, "getObject", List.of(type)), this.resultSet.getObject(column, type));
                }
            }
        } catch (SQLException ex) {
            // converted from the original value instead, or fails when read
        }
    }

    private static boolean isVendorTimestamp(Object value) {
        String typeName = value.getClass().getName();
        return typeName.startsWith("oracle.sql.TIMESTAMP") || typeName.equals("microsoft.sql.DateTimeOffset");
    }

    /** Whether the bytes are not a binary column's, so that the driver has a text for them (H2 JSON, MySQL BIT). */
    private boolean isTextInBytes(int column, Object value) throws SQLException {
        return value instanceof byte[] && !BINARY_TYPES.contains(castToNonNull(this.metaData).getColumnType(column));
    }

    private @Nullable Object readOriginalValue(Row row, int column) {
        try {
            return CachedValues.toCache(this.resultSet.getObject(column));
        } catch (SQLException ex) {
            // getObject() rejects some values that have a text (MySQL zero dates, PostgreSQL money)
            try {
                return this.resultSet.getString(column);
            } catch (SQLException ignored) {
                // continue below
            }
            // some drivers read a column only once: use what the application read
            // shortcut: getInt() etc. on NULL then replays as 0, not NULL; check wasNull() after the first read if such a driver needs it
            for (Map.Entry<TypedRead, @Nullable Object> read : row.typedValues.entrySet()) {
                if (read.getKey().column() == column) {
                    return read.getValue();
                }
            }
            return ex;  // fails when the column is read, not here: the application may not use it
        }
    }

    /** PostgreSQL's 'infinity': a Calendar does not change it in any column. */
    private static boolean isInfinite(Timestamp timestamp) {
        return Math.abs(timestamp.getTime()) > 1L << 60;
    }

    /**
     * A {@code Calendar} changes the value of a timestamp without time zone, but not of one with time zone. Metadata
     * does not tell them apart (PostgreSQL), so ask the driver with a zone that differs from the default.
     */
    private boolean isInstantColumn(int column, Timestamp timestamp) {
        int otherOffset = TimeZone.getDefault().getOffset(timestamp.getTime()) + 3_600_000;
        try {
            return timestamp.equals(this.resultSet.getTimestamp(column, Calendar.getInstance(new SimpleTimeZone(otherOffset, "other"))));
        } catch (SQLException ex) {
            return false;
        }
    }

    private @Nullable Object getFromDriver(ResultSetProxyHandler handler, Method method, @Nullable Object[] args, MethodExecutionContext methodContext) throws Throwable {
        int column = determineColumnIndex(args);
        Object result = handler.proceedExecution(method, this.resultSet, args, methodContext, null);
        Row row = currentRow();
        if (row == null || column < 1 || column > row.values.length) {
            return result;  // the driver rejects these; only an interceptor gets here
        }
        Object value = CachedValues.toCache(result);
        if (isPlainGetObject(method, args)) {
            row.values[column - 1] = value;
        } else {
            row.typedValues.put(typedRead(column, method, args), value);
        }
        Class<?> target = targetType(method, args);
        if (value != null && (target == InputStream.class || target == Reader.class)) {
            return CachedValues.convert(value, target, null, false);  // the driver's stream is used up
        }
        return result;
    }

    private @Nullable Object getFromCache(Method method, @Nullable Object[] args) throws SQLException {
        Row row = currentRow();
        if (row == null) {
            throw new SQLException(this.position == -1 ? "Result set not advanced. Call next before any get method!"
                    : format("Result set exhausted. There were %d result(s) only", this.rows.size()));
        }
        int column = determineColumnIndex(args);
        if (column < 1 || column > row.values.length) {
            throw new SQLException(format("Invalid column index %d. There are %d column(s)", column, row.values.length));
        }

        Class<?> target = targetType(method, args);
        Object original = row.values[column - 1];
        TypedRead read = typedRead(column, method, args);
        if (!isPlainGetObject(method, args) && row.typedValues.containsKey(read)) {
            Object value = row.typedValues.get(read);
            this.wasNull = value == null || (original == null && method.getReturnType().isPrimitive());
            return value == null ? null : CachedValues.convert(value, target, null, false);
        }

        if (original instanceof SQLException failure) {
            throw new SQLException(format("The driver could not read column %d", column), failure);
        }
        this.wasNull = original == null;
        if (original == null) {
            return method.getReturnType().isPrimitive() ? CachedValues.convert(0, target, null, false) : null;
        }
        boolean text = target == String.class || target == Reader.class || target == InputStream.class && !(original instanceof byte[]);
        Object driverForm = text ? row.texts[column - 1] : target.isInstance(original) ? null : row.timestamps[column - 1];
        Object source = driverForm != null ? driverForm : original;
        Object option = args.length > 1 ? args[1] : null;
        ZoneId zone = option instanceof Calendar calendar ? calendar.getTimeZone().toZoneId() : null;
        boolean instant = TRUE.equals(instantColumns()[column - 1]) || source instanceof Timestamp t && isInfinite(t);
        Object value = CachedValues.convert(source, target, zone, instant);
        return option instanceof Integer scale && value instanceof BigDecimal number ? number.setScale(scale, RoundingMode.HALF_UP) : value;
    }

    private static boolean isPlainGetObject(Method method, @Nullable Object[] args) {
        return method.getName().equals("getObject") && args.length == 1;
    }

    private static TypedRead typedRead(int column, Method method, @Nullable Object[] args) {
        List<@Nullable Object> options = new ArrayList<>();
        for (int i = 1; i < args.length; i++) {
            options.add(args[i] instanceof Calendar calendar ? calendar.getTimeZone().getID() : args[i]);  // only the zone matters
        }
        return new TypedRead(column, method.getName(), options);
    }

    private static Class<?> targetType(Method method, @Nullable Object[] args) {
        Class<?> type = args.length > 1 && args[1] instanceof Class<?> requested ? requested : method.getReturnType();
        return MethodType.methodType(type).wrap().returnType();
    }

    private int determineColumnIndex(@Nullable Object[] args) throws SQLException {
        Object lookup = Objects.requireNonNull(args[0]);  // getXxx(int|String): never null
        if (lookup instanceof Integer index) {
            return index;
        }
        instantColumns();  // fills labelToIndex
        String label = (String) lookup;
        String key = label.toUpperCase(Locale.ROOT);
        Integer index = this.labelToIndex.get(key);
        if (index == null) {
            index = findColumn(label);
            this.labelToIndex.put(key, index);
        }
        return index;
    }

    /** Some drivers accept more than labels, such as the column's name (H2, HSQLDB) or {@code table.label} (MySQL). */
    private int findColumn(String label) throws SQLException {
        SQLException cause = null;
        try {
            int index = this.resultSet.findColumn(label);
            if (index > 0) {
                return index;
            }
        } catch (SQLException ex) {
            cause = ex;
        }
        throw new SQLException(format("Unknown column name '%s'", label), cause);
    }
}
