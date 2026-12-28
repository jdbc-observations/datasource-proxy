package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.ProxyConfig;
import net.ttddyy.dsproxy.DataSourceProxyException;

import org.jspecify.annotations.Nullable;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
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
 * {@link java.sql.ResultSet} proxy handler that lets a {@link java.sql.ResultSet} be consumed more than once by caching the rows it
 * reads.
 *
 * <p>Created by {@link JdbcProxies} for {@link net.ttddyy.dsproxy.ResultSetProxyMode#REPEATABLE_READ} through
 * {@link #create}; otherwise use {@link Builder}.
 *
 * @author Liam Williams
 * @author Réda Housni Alaoui
 * @since 1.4
 */
public class RepeatableReadResultSetProxyHandler extends ProxyHandlerSupport {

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

    public static class Builder {
        private ResultSet resultSet;
        private List<QueryInfo> queries = List.of();
        private boolean generatedKeys;
        private ConnectionInfo connectionInfo;
        private Statement proxyStatement;
        private ProxyConfig proxyConfig;
        private Map<String, Integer> columnNameToIndex;
        private int columnCount;

        @SuppressWarnings("NullAway.Init")  // required values are set through the builder methods
        public Builder() {
        }

        public static Builder create() {
            return new Builder();
        }

        public RepeatableReadResultSetProxyHandler build() {
            RepeatableReadResultSetProxyHandler handler = new RepeatableReadResultSetProxyHandler(this.queries, this.generatedKeys);
            handler.resultSet = this.resultSet;
            handler.connectionInfo = this.connectionInfo;
            handler.proxyStatement = Objects.requireNonNull(this.proxyStatement, "proxyStatement");
            handler.proxyConfig = this.proxyConfig;
            handler.columnNameToIndex = this.columnNameToIndex;
            handler.columnCount = this.columnCount;
            return handler;
        }

        public Builder resultSet(ResultSet resultSet) {
            this.resultSet = resultSet;
            return this;
        }

        /**
         * @param queries queries that produced the result set
         * @return this builder
         * @since 2.0.0
         */
        public Builder queries(List<QueryInfo> queries) {
            this.queries = Objects.requireNonNull(queries, "queries");
            return this;
        }

        /**
         * @param generatedKeys whether the result set holds generated keys
         * @return this builder
         * @since 2.0.0
         */
        public Builder generatedKeys(boolean generatedKeys) {
            this.generatedKeys = generatedKeys;
            return this;
        }

        public Builder connectionInfo(ConnectionInfo connectionInfo) {
            this.connectionInfo = connectionInfo;
            return this;
        }

        /**
         * @param proxyStatement the proxy {@code Statement} that created the result set; returned from
         *                       {@code getStatement()}. Required: {@link #build()} throws without it.
         * @return this builder
         * @since 2.0.0
         */
        public Builder proxyStatement(Statement proxyStatement) {
            this.proxyStatement = proxyStatement;
            return this;
        }

        public Builder proxyConfig(ProxyConfig proxyConfig) {
            this.proxyConfig = proxyConfig;
            return this;
        }

        public Builder columnNameToIndex(Map<String, Integer> columnNameToIndex) {
            this.columnNameToIndex = columnNameToIndex;
            return this;
        }

        public Builder columnCount(int columnCount) {
            this.columnCount = columnCount;
            return this;
        }
    }

    /**
     * Create a handler, reading the column labels from the result set's metadata.
     *
     * @since 2.0.0
     */
    public static RepeatableReadResultSetProxyHandler create(ResultSet resultSet, List<QueryInfo> queries, boolean generatedKeys,
                                                             ConnectionInfo connectionInfo, Statement proxyStatement,
                                                             ProxyConfig proxyConfig) {
        Map<String, Integer> columnNameToIndex = columnNameToIndex(resultSet);
        return Builder.create()
                .resultSet(resultSet)
                .queries(queries)
                .generatedKeys(generatedKeys)
                .connectionInfo(connectionInfo)
                .proxyStatement(proxyStatement)
                .proxyConfig(proxyConfig)
                .columnNameToIndex(columnNameToIndex)
                .columnCount(columnNameToIndex.size())
                .build();
    }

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

    private final List<QueryInfo> queries;
    private final boolean generatedKeys;
    private Map<String, Integer> columnNameToIndex;
    private ResultSet resultSet;
    private ConnectionInfo connectionInfo;
    private Statement proxyStatement;
    private int columnCount;
    private ProxyConfig proxyConfig;

    private int rowCount;
    private int resultPointer;
    private boolean resultSetConsumed;
    private boolean closed;
    private @Nullable Object @Nullable [] currentResult;
    private final List<@Nullable Object[]> cachedResults = new ArrayList<>();

    private boolean wasNull;

    /**
     * @param queries queries that produced the result set
     * @param generatedKeys whether the result set holds generated keys
     * @since 2.0.0
     */
    @SuppressWarnings("NullAway.Init")  // the remaining fields are set by Builder.build()
    protected RepeatableReadResultSetProxyHandler(List<QueryInfo> queries, boolean generatedKeys) {
        this.queries = queries;
        this.generatedKeys = generatedKeys;
    }

    @Override
    public @Nullable Object invoke(Object proxy, Method method, @Nullable Object @Nullable [] args) throws Throwable {
        boolean consumedBefore = this.resultSetConsumed;
        Object result = proceedMethodExecution(this.proxyConfig, this.resultSet, this.connectionInfo, proxy, method, args);
        // no row hook on replay; checks the method as called, not a beforeMethod replacement (intentional)
        if (!consumedBefore && isNextMethod(method) && TRUE.equals(result)) {
            fireEachResultRow(this.proxyConfig, (ResultSet) proxy, ++this.rowCount, this.queries, this.generatedKeys, this.connectionInfo);
        }
        return result;
    }

    @Override
    protected @Nullable Object performProxyHandler(Object proxy, Method method, @Nullable Object[] args, MethodExecutionContext methodContext) throws Throwable {
        final String methodName = method.getName();

        if (isCommonMethod(methodName)) {
            return handleCommonMethod(methodName, this.resultSet, this.proxyConfig, args);
        } else if (methodName.equals("close")) {
            this.closed = true;
            return proceedExecution(method, this.resultSet, args, methodContext, null);
        } else if (methodName.equals("getStatement")) {
            proceedExecution(method, this.resultSet, args, methodContext, null);  // keep the driver's checks, e.g. closed result set
            return this.proxyStatement;
        }

        if (UNSUPPORTED_METHODS.contains(methodName) || methodName.startsWith("update")) {
            throw new SQLFeatureNotSupportedException(format("Method '%s' is not supported by this proxy", method));
        }

        boolean intercepted = isGetMethod(method) || isWasNullMethod(method) || isNextMethod(method)
                || isBeforeFirstMethod(method) || POSITION_METHODS.contains(methodName);
        if (!intercepted) {
            return proceedExecution(method, this.resultSet, args, methodContext, null);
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
                return proceedExecution(method, this.resultSet, args, methodContext, null);
            }
            if (isGetMethod(method)) {
                return handleGetMethodByDelegating(method, args, methodContext);
            }
            if (POSITION_METHODS.contains(methodName)) {
                return proceedExecution(method, this.resultSet, args, methodContext, null);
            }

            beforeNextOrBeforeFirst();
            if (isNextMethod(method)) {
                return handleNextMethodByDelegating(method, args, methodContext);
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

    private @Nullable Object handleNextMethodByDelegating(Method method, @Nullable Object[] args, MethodExecutionContext methodContext) throws Throwable {
        Object result = proceedExecution(method, this.resultSet, args, methodContext, null);
        if (TRUE.equals(result)) {
            @Nullable Object[] row = new Object[columnCount + 1];
            Arrays.fill(row, UNCONSUMED_RESULT_COLUMN);
            currentResult = row;
            cachedResults.add(row);
        }
        return result;
    }

    private @Nullable Object handleGetMethodByDelegating(Method method, @Nullable Object[] args, MethodExecutionContext methodContext) throws Throwable {
        int columnIndex = determineColumnIndex(args);
        Object result = proceedExecution(method, this.resultSet, args, methodContext, null);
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

    /**
     * Determine whether the retrieved value is {@code null} for {@link #wasNull}.
     * <p>Subclasses may override this method to provide a more sophisticated {@code wasNull} check.
     *
     * @param value  result value
     * @param method getX method
     * @param args   method arguments
     * @return {@code true} if value is considered as {@code null}.
     */
    protected boolean isNullValue(@Nullable Object value, Method method, @Nullable Object[] args) {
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
