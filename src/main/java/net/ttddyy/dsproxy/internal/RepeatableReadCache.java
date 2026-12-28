package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.DataSourceProxyException;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;

import org.jspecify.annotations.Nullable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static java.lang.Boolean.TRUE;
import static java.lang.String.format;

/**
 * Per-{@link ResultSet} row cache for {@link net.ttddyy.dsproxy.ResultSetProxyMode#REPEATABLE_READ}: lets a result
 * set be consumed more than once. Cache hits answer without calling the driver, so they never reach
 * {@link net.ttddyy.dsproxy.JdbcInterceptor}s; first-pass reads delegate through the chain and record what it returns.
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

    private static final Map<String, Method> NUMBER_X_VALUE_METHOD_PER_NUMERIC_TYPE = Arrays.stream(Number.class.getDeclaredMethods())
            .filter(method -> method.getName().endsWith("Value"))
            .collect(Collectors.toUnmodifiableMap(method -> method.getName().substring(0, method.getName().indexOf("Value")), method -> method));

    private static final Object UNCONSUMED_RESULT_COLUMN = new Object();


    private static Map<String, Integer> columnNameToIndex(ResultSet resultSet) {
        try {
            ResultSetMetaData metaData = resultSet.getMetaData();
            int columnCount = metaData.getColumnCount();
            Map<String, Integer> columnNameToIndex = new HashMap<>();
            for (int i = 1; i <= columnCount; i++) {
                columnNameToIndex.put(metaData.getColumnLabel(i).toUpperCase(), i);
            }
            return columnNameToIndex;
        } catch (SQLException e) {
            throw new DataSourceProxyException("Failed to obtain resultset metadata", e);
        }
    }


    private final ResultSet resultSet;
    private final Map<String, Integer> columnNameToIndex;
    private final int columnCount;

    private int resultPointer;
    private boolean resultSetConsumed;
    private boolean closed;
    private @Nullable Object @Nullable [] currentResult;
    private final List<@Nullable Object[]> cachedResults = new ArrayList<>();

    private boolean wasNull;

    RepeatableReadCache(ResultSet resultSet, Map<String, Integer> columnNameToIndex, int columnCount) {
        this.resultSet = resultSet;
        this.columnNameToIndex = columnNameToIndex;
        this.columnCount = columnCount;
    }

    static RepeatableReadCache from(ResultSet resultSet) {
        Map<String, Integer> columnNameToIndex = columnNameToIndex(resultSet);
        return new RepeatableReadCache(resultSet, columnNameToIndex, columnNameToIndex.size());
    }

    /**
     * @return {@code true} once the result set was consumed and calls are served from the cache (replay)
     */
    boolean isConsumed() {
        return this.resultSetConsumed;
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

        boolean intercepted = isGetMethod(method) || isWasNullMethod(method) || isNextMethod(method)
                || isBeforeFirstMethod(method) || POSITION_METHODS.contains(methodName);
        if (!intercepted) {
            return handler.proceedExecution(method, this.resultSet, args, methodContext, null);
        }

        if (this.closed) {
            throw new SQLException("Already closed");
        }
        if (this.resultSetConsumed) {
            if (isWasNullMethod(method)) {
                return this.wasNull;
            }
            if (isGetMethod(method)) {
                return handleGetMethodUsingCache(method, args);
            }
            if (isNextMethod(method)) {
                return handleNextMethodUsingCache();
            }
            if (isBeforeFirstMethod(method)) {
                this.resultPointer = -1;
                this.currentResult = null;
                return null;
            }
            return handlePositionMethodUsingCache(methodName);
        } else {
            if (isWasNullMethod(method)) {
                return handler.proceedExecution(method, this.resultSet, args, methodContext, null);
            }
            if (isGetMethod(method)) {
                return handleGetMethodByDelegating(handler, method, args, methodContext);
            }
            if (POSITION_METHODS.contains(methodName)) {
                return handler.proceedExecution(method, this.resultSet, args, methodContext, null);
            }

            beforeNextOrBeforeFirst();
            if (isNextMethod(method)) {
                return handleNextMethodByDelegating(handler, method, args, methodContext);
            }
            if (isBeforeFirstMethod(method)) {
                resultPointer = -1;
                resultSetConsumed = true;
                return null;
            }
            throw new IllegalStateException("Unexpected intercepted method: " + method);
        }
    }

    private Object handlePositionMethodUsingCache(String methodName) {
        int size = this.cachedResults.size();
        return switch (methodName) {
            case "getRow" -> this.resultPointer >= 0 && this.resultPointer < size ? this.resultPointer + 1 : 0;
            case "isBeforeFirst" -> this.resultPointer == -1 && size > 0;
            case "isAfterLast" -> this.resultPointer >= size && size > 0;
            case "isFirst" -> this.resultPointer == 0;
            default -> size > 0 && this.resultPointer == size - 1; // isLast
        };
    }

    private void beforeNextOrBeforeFirst() throws SQLException {
        if (currentResult == null) {
            return;
        }
        for (int i = 1; i < currentResult.length; i++) {
            Object resultColumn = currentResult[i];
            if (resultColumn != UNCONSUMED_RESULT_COLUMN) {
                continue;
            }
            currentResult[i] = resultSet.getObject(i);
        }
    }

    private @Nullable Object handleNextMethodByDelegating(ResultSetProxyHandler handler, Method method, @Nullable Object[] args, MethodExecutionContext methodContext) throws Throwable {
        Object result = handler.proceedExecution(method, this.resultSet, args, methodContext, null);
        if (TRUE.equals(result)) {
            @Nullable Object[] row = new Object[columnCount + 1];
            Arrays.fill(row, UNCONSUMED_RESULT_COLUMN);
            currentResult = row;
            cachedResults.add(row);
        }
        return result;
    }

    private @Nullable Object handleGetMethodByDelegating(ResultSetProxyHandler handler, Method method, @Nullable Object[] args, MethodExecutionContext methodContext) throws Throwable {
        int columnIndex = determineColumnIndex(args);
        Object result = handler.proceedExecution(method, this.resultSet, args, methodContext, null);
        Objects.requireNonNull(currentResult)[columnIndex] = result;  // set by next(); the driver rejects get before next
        return result;
    }

    private Object handleNextMethodUsingCache() {
        if (resultPointer < cachedResults.size() - 1) {
            resultPointer++;
            currentResult = cachedResults.get(resultPointer);
            return true;
        } else {
            resultPointer++;
            currentResult = null;
            return false;
        }
    }

    private @Nullable Object handleGetMethodUsingCache(Method method, @Nullable Object[] args) throws SQLException, InvocationTargetException, IllegalAccessException {
        if (resultPointer == -1) {
            throw new SQLException("Result set not advanced. Call next before any get method!");
        } else if (resultPointer < cachedResults.size()) {
            int columnIndex = determineColumnIndex(args);
            Object columnValue = Objects.requireNonNull(currentResult)[columnIndex];  // pointer is on a cached row
            this.wasNull = isNullValue(columnValue, method, args);
            if (!(columnValue instanceof Number)) {
                return columnValue;
            }
            return convertNumberToExpectedType(method.getName(), (Number) columnValue);
        } else {
            throw new SQLException(format("Result set exhausted. There were %d result(s) only", cachedResults.size()));
        }
    }

    private boolean isNullValue(@Nullable Object value, Method method, @Nullable Object[] args) {
        return value == null;
    }

    private Object convertNumberToExpectedType(String getMethodName, Number value) throws InvocationTargetException, IllegalAccessException {
        String targetTypeName = getMethodName.substring("get".length()).toLowerCase();
        Method converter = NUMBER_X_VALUE_METHOD_PER_NUMERIC_TYPE.get(targetTypeName);
        if (converter == null) {
            return value;
        }
        return converter.invoke(value);
    }

    private boolean isGetMethod(Method method) {
        return method.getName().startsWith("get") && method.getParameterTypes().length > 0;
    }

    private boolean isNextMethod(Method method) {
        return method.getName().equals("next");
    }

    private boolean isBeforeFirstMethod(Method method) {
        return method.getName().equals("beforeFirst");
    }

    private boolean isWasNullMethod(Method method) {
        return method.getName().equals("wasNull");
    }

    private int determineColumnIndex(@Nullable Object[] args) throws SQLException {
        Object lookup = Objects.requireNonNull(args[0]);  // getXxx(int|String): never null
        if (lookup instanceof Integer) {
            return (Integer) lookup;
        }
        String columnName = (String) lookup;
        Integer indexForColumnName = columnNameToIndex(columnName);
        if (indexForColumnName != null) {
            return indexForColumnName;
        } else {
            throw new SQLException(format("Unknown column name '%s'", columnName));
        }
    }

    private @Nullable Integer columnNameToIndex(String columnName) {
        return columnNameToIndex.get(columnName.toUpperCase());
    }
}
