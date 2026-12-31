package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.DataSourceProxyException;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;

import org.jspecify.annotations.Nullable;

import java.io.InputStream;
import java.io.Reader;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Timestamp;
import java.time.ZoneId;
import java.time.temporal.Temporal;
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

import static java.lang.Boolean.TRUE;
import static java.lang.String.format;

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

    private static final Object UNREAD = new Object();

    /** A getter call other than {@code getObject(column)}; {@code options} are the arguments after the column. */
    private record TypedRead(int column, String methodName, List<@Nullable Object> options) {
    }

    private static final class Row {
        private final @Nullable Object[] values;  // original values, as getObject(column) returns them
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
    private final @Nullable Boolean[] instantColumns;  // see isInstantColumn
    private final List<Row> rows = new ArrayList<>();

    private int position = -1;  // index of the current row; -1: before first, rows.size(): after last
    private boolean exhausted;  // the driver has no more rows
    private boolean rewound;
    private boolean closed;
    private boolean lastReadFromCache;
    private boolean wasNull;

    private RepeatableReadCache(ResultSet resultSet) throws SQLException {
        this.resultSet = resultSet;
        ResultSetMetaData metaData = resultSet.getMetaData();
        int columnCount = metaData.getColumnCount();
        this.instantColumns = new Boolean[columnCount];
        for (int i = 1; i <= columnCount; i++) {
            this.labelToIndex.putIfAbsent(metaData.getColumnLabel(i).toUpperCase(Locale.ROOT), i);  // JDBC: the first one wins
        }
    }

    static RepeatableReadCache from(ResultSet resultSet) {
        try {
            return new RepeatableReadCache(resultSet);
        } catch (SQLException e) {
            throw new DataSourceProxyException("Failed to obtain resultset metadata", e);
        }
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
            this.rows.add(new Row(this.instantColumns.length));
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
     * Read what cannot be derived from the original value: the driver's text of a date, time or boolean, and the
     * {@link Timestamp} of a vendor type.
     */
    private void readDriverForms(Row row, int column) {
        Object value = row.values[column - 1];
        boolean vendorTimestamp = value != null && value.getClass().getName().startsWith("oracle.sql.TIMESTAMP");
        if (!vendorTimestamp && !(value instanceof Boolean || value instanceof java.util.Date || value instanceof Temporal)) {
            return;
        }
        try {
            row.texts[column - 1] = this.resultSet.getString(column);
            if (vendorTimestamp) {
                row.timestamps[column - 1] = this.resultSet.getTimestamp(column);
            }
        } catch (SQLException ex) {
            // converted from the original value instead
        }
        Object timestamp = vendorTimestamp ? row.timestamps[column - 1] : value;
        if (this.instantColumns[column - 1] == null && timestamp instanceof Timestamp) {
            this.instantColumns[column - 1] = isInstantColumn(column, (Timestamp) timestamp);
        }
    }

    private @Nullable Object readOriginalValue(Row row, int column) throws SQLException {
        try {
            return CachedValues.toCache(this.resultSet.getObject(column));
        } catch (SQLException ex) {
            // some drivers read a column only once: use what the application read
            // shortcut: getInt() etc. on NULL then replays as 0, not NULL; check wasNull() after the first read if such a driver needs it
            for (Map.Entry<TypedRead, @Nullable Object> read : row.typedValues.entrySet()) {
                if (read.getKey().column() == column) {
                    return read.getValue();
                }
            }
            throw ex;
        }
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

        this.wasNull = original == null;
        if (original == null) {
            return method.getReturnType().isPrimitive() ? CachedValues.convert(0, target, null, false) : null;
        }
        boolean text = target == String.class || target == Reader.class || target == InputStream.class;
        Object driverForm = text ? row.texts[column - 1] : target.isInstance(original) ? null : row.timestamps[column - 1];
        Object source = driverForm != null ? driverForm : original;
        Object option = args.length > 1 ? args[1] : null;
        ZoneId zone = option instanceof Calendar calendar ? calendar.getTimeZone().toZoneId() : null;
        Object value = CachedValues.convert(source, target, zone, TRUE.equals(this.instantColumns[column - 1]));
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
        String label = (String) lookup;
        Integer index = this.labelToIndex.get(label.toUpperCase(Locale.ROOT));
        if (index == null) {
            throw new SQLException(format("Unknown column name '%s'", label));
        }
        return index;
    }
}
