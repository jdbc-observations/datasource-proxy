package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.JdbcProxyFactory;
import net.ttddyy.dsproxy.ParameterKey;
import net.ttddyy.dsproxy.ParameterSetOperation;
import net.ttddyy.dsproxy.ProxyConfig;

import static net.ttddyy.dsproxy.internal.Nulls.castToNonNull;
import org.jspecify.annotations.Nullable;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.StatementType;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.transform.ParameterReplacer;
import net.ttddyy.dsproxy.transform.ParameterTransformer;
import net.ttddyy.dsproxy.transform.QueryTransformer;
import net.ttddyy.dsproxy.transform.TransformInfo;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static net.ttddyy.dsproxy.internal.StatementMethodNames.GET_GENERATED_KEYS_METHOD;
import static net.ttddyy.dsproxy.internal.StatementMethodNames.GET_RESULTSET_METHOD;
import static net.ttddyy.dsproxy.internal.StatementMethodNames.METHODS_TO_RETURN_RESULTSET;

/**
 * Proxy handler for {@link Statement}, {@link PreparedStatement} and {@link CallableStatement}: part of the extension
 * point (see {@link JdbcProxyFactory}).
 *
 * <p>Create one per proxy with {@link Builder}: {@code statement(target, StatementType)}, {@code query(sql)} for
 * prepared and callable statements, {@code connectionInfo}, {@code proxyConnection} (the proxy the statement's
 * {@code getConnection()} returns), {@code proxyConfig} and {@code generateKey}. It fires {@code beforeQuery} /
 * {@code afterQuery} around executions and proxies returned {@code ResultSet}s through
 * {@code proxyConfig.getJdbcProxyFactory()}.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.2
 */
public class StatementProxyHandler extends ProxyHandlerSupport {

    @SuppressWarnings("NullAway.Init")  // fields are set by Builder.build()
    public StatementProxyHandler() {
    }

    /**
     * Builder for {@link StatementProxyHandler}.
     *
     * @since 1.4.2
     */
    public static class Builder {
        private Statement statement;
        private StatementType statementType;
        private @Nullable String query;  // null for a plain Statement
        private ConnectionInfo connectionInfo;
        private Connection proxyConnection;
        private ProxyConfig proxyConfig;
        private boolean generateKey;

        @SuppressWarnings("NullAway.Init")  // required values are set through the builder methods
        public Builder() {
        }

        public static Builder create() {
            return new Builder();
        }

        public StatementProxyHandler build() {
            StatementProxyHandler handler = new StatementProxyHandler();
            handler.statement = this.statement;
            handler.query = this.query;
            handler.connectionInfo = this.connectionInfo;
            handler.proxyConnection = this.proxyConnection;
            handler.proxyConfig = this.proxyConfig;
            handler.statementType = this.statementType;
            handler.generateKey = this.generateKey;
            return handler;
        }

        public Builder statement(Statement statement, StatementType statementType) {
            this.statement = statement;
            this.statementType = statementType;
            return this;
        }

        public Builder query(@Nullable String query) {
            this.query = query;
            return this;
        }

        public Builder connectionInfo(ConnectionInfo connectionInfo) {
            this.connectionInfo = connectionInfo;
            return this;
        }

        public Builder proxyConnection(Connection proxyConnection) {
            this.proxyConnection = proxyConnection;
            return this;
        }

        public Builder proxyConfig(ProxyConfig proxyConfig) {
            this.proxyConfig = proxyConfig;
            return this;
        }

        public Builder generateKey(boolean generateKey) {
            this.generateKey = generateKey;
            return this;
        }
    }

    private Statement statement;
    private StatementType statementType;
    private @Nullable String query;  // null for a plain Statement
    private ConnectionInfo connectionInfo;

    // when same key(index/name) is used for parameter set operation, old value will be replaced. To implement that logic
    // using a map, so that putting same key will override the entry.
    private Map<ParameterKey, ParameterSetOperation> parameters = new LinkedHashMap<>();

    private List<@Nullable String> batchQueries = new ArrayList<>();  // used for batch statement
    private List<Map<ParameterKey, ParameterSetOperation>> batchParameters = new ArrayList<>();

    private Connection proxyConnection;
    private ProxyConfig proxyConfig;
    private @Nullable ResultSet generatedKeys;
    // queries of the latest execution; handed to the ResultSet handler, also for getResultSet()/getGeneratedKeys()
    private List<QueryInfo> lastQueries = List.of();
    private boolean generateKey;  // set true if auto-generate keys is enabled at "Connection#prepareStatement()"

    /**
     * Handles one call on the proxy {@code Statement}. The proxy forwards every call here: {@link JdbcProxies} passes this handler to the
     * {@link net.ttddyy.dsproxy.JdbcProxyFactory} as the proxy's {@link java.lang.reflect.InvocationHandler}.
     *
     * @param proxy the proxy object the call was made on (not the target)
     * @param method the invoked {@code java.sql} / {@code javax.sql} interface method
     * @param args the call's arguments; {@code null} or empty for a no-arg method
     * @return the value to return from the proxy
     * @throws Throwable what the target or a listener threw
     */
    @Override
    public @Nullable Object invoke(Object proxy, Method method, @Nullable Object @Nullable [] args) throws Throwable {
        return proceedMethodExecution(this.proxyConfig, this.statement, this.connectionInfo, proxy, method, args);
    }

    @Override
    protected ProxyConfig proxyConfig() {
        return this.proxyConfig;
    }

    @Override
    protected @Nullable Object performProxyHandler(Object proxy, Method method, @Nullable Object[] args, MethodExecutionContext methodContext) throws Throwable {
        final String methodName = method.getName();

        if (!StatementMethodNames.METHODS_TO_INTERCEPT.contains(methodName)) {
            return proceedExecution(method, this.statement, args, methodContext, null);
        }

        QueryTransformer queryTransformer = this.proxyConfig.getQueryTransformer();
        ParameterTransformer parameterTransformer = this.proxyConfig.getParameterTransformer();
        ProxyDataSourceListener listener = this.proxyConfig.getListener();

        if (isCommonMethod(methodName)) {
            return handleCommonMethod(methodName, this.statement, this.proxyConfig, args);
        }

        // "getConnection"
        if (StatementMethodNames.GET_CONNECTION_METHOD.equals(methodName)) {
            return this.proxyConnection;
        }

        // handle add/clear batch related methods
        if (StatementType.STATEMENT == statementType) {
            if ("addBatch".equals(methodName) || "clearBatch".equals(methodName)) {
                if ("addBatch".equals(methodName)) {
                    String batchQuery = null;  // null SQL skips the transformer and passes through to the driver
                    if (args[0] instanceof String query) {
                        final TransformInfo transformInfo = new TransformInfo(Statement.class, this.connectionInfo.getDataSourceName(), query, true, batchQueries.size());
                        batchQuery = queryTransformer.transformQuery(transformInfo);
                        args[0] = batchQuery;  // replace to the new query
                    }
                    batchQueries.add(batchQuery);
                } else {  // for "clearBatch" method
                    batchQueries.clear();
                }

                // proceed execution, no need to call listener
                return proceedExecution(method, this.statement, args, methodContext, null);
            }

        } else {
            PreparedStatement ps = (PreparedStatement) this.statement;

            if (StatementMethodNames.METHODS_TO_OPERATE_PARAMETER.contains(methodName)) {

                // for parameter operation method
                if (StatementMethodNames.PARAMETER_METHODS.contains(methodName)) {

                    // operation to set or clear parameterOperationHolder
                    if ("clearParameters".equals(methodName)) {
                        parameters.clear();
                    } else {

                        ParameterKey parameterKey;
                        Object key = args[0];  // setXxx(index|name, ...)
                        if (key instanceof Integer index) {
                            parameterKey = new ParameterKey(index);
                        } else if (key instanceof String name) {
                            parameterKey = new ParameterKey(name);
                        } else {
                            return proceedExecution(method, ps, args, methodContext, null);
                        }

                        // when same key is specified, old value will be overridden
                        parameters.put(parameterKey, new ParameterSetOperation(method, args));
                    }

                } else if (StatementMethodNames.BATCH_PARAM_METHODS.contains(methodName)) {

                    // Batch parameter operation
                    if ("addBatch".equals(methodName)) {

                        // TODO: check
                        transformParameters(parameterTransformer, ps, true, batchParameters.size());

                        // copy values
                        Map<ParameterKey, ParameterSetOperation> newParams = new LinkedHashMap<>(parameters);
                        batchParameters.add(newParams);

                        parameters.clear();
                    } else if ("clearBatch".equals(methodName)) {
                        batchParameters.clear();
                    }
                }

                // proceed execution, no need to call listener
                return proceedExecution(method, ps, args, methodContext, null);
            }

        }


        // query execution methods

        final List<QueryInfo> queries = new ArrayList<>();
        boolean isBatchExecution = StatementMethodNames.BATCH_EXEC_METHODS.contains(methodName);
        int batchSize = 0;

        // "executeBatch", "executeLargeBatch"
        if (isBatchExecution) {
            if (StatementType.STATEMENT == statementType) {

                for (@Nullable String batchQuery : batchQueries) {
                    queries.add(new QueryInfo(batchQuery));
                }
                batchSize = batchQueries.size();
                batchQueries.clear();
            } else {
                // one query with multiple parameters
                QueryInfo queryInfo = new QueryInfo(castToNonNull(this.query));
                for (Map<ParameterKey, ParameterSetOperation> params : batchParameters) {
                    queryInfo.getParametersList().add(new ArrayList<>(params.values()));
                }
                queries.add(queryInfo);

                batchSize = batchParameters.size();
                batchParameters.clear();
            }

            //  "executeQuery", "executeUpdate", "execute", "executeLargeUpdate"
        } else if (StatementMethodNames.QUERY_EXEC_METHODS.contains(methodName)) {
            QueryInfo queryInfo;
            if (StatementType.STATEMENT == statementType) {
                String execQuery = null;  // null SQL skips the transformer and passes through to the driver
                if (args[0] instanceof String query) {
                    final TransformInfo transformInfo = new TransformInfo(Statement.class, this.connectionInfo.getDataSourceName(), query, false, 0);
                    execQuery = queryTransformer.transformQuery(transformInfo);
                    args[0] = execQuery; // replace to the new query
                }

                queryInfo = new QueryInfo(execQuery);
            } else {
                PreparedStatement ps = (PreparedStatement) this.statement;
                transformParameters(parameterTransformer, ps, false, 0);

                queryInfo = new QueryInfo(castToNonNull(this.query));
                queryInfo.getParametersList().add(new ArrayList<>(parameters.values()));
            }
            queries.add(queryInfo);
        }

        if (isBatchExecution || StatementMethodNames.QUERY_EXEC_METHODS.contains(methodName)) {
            this.generatedKeys = null;  // keys of the previous execution; the driver closes them
            if (proxyConfig.isResultSetProxyEnabled() || proxyConfig.isGeneratedKeysProxyEnabled()) {
                this.lastQueries = List.copyOf(queries);
            }
        }

        final boolean isGetGeneratedKeysMethod = GET_GENERATED_KEYS_METHOD.equals(methodName);

        // For "getGeneratedKeys()", if auto retrieval is enabled and retrieved resultset is still open, return it from
        // the cache. If it is already closed, then proceed to invoke the actual "getGeneratedKeys()" method.
        if (isGetGeneratedKeysMethod && this.generatedKeys != null) {
            if (this.generatedKeys.isClosed()) {
                this.generatedKeys = null;
            } else {
                return this.generatedKeys;  // return from cache
            }
        }

        final MutableQueryExecutionContext queryContext = new MutableQueryExecutionContext();
        queryContext.setDataSourceName(this.connectionInfo.getDataSourceName());
        queryContext.setConnectionId(this.connectionInfo.getConnectionId());
        queryContext.setIsolationLevel(this.connectionInfo.getIsolationLevel());
        queryContext.setStatement(this.statement);
        queryContext.setStatementType(StatementType.valueOf(this.statement));
        queryContext.setBatch(isBatchExecution);
        queryContext.setBatchSize(batchSize);
        queryContext.setMethod(method);
        queryContext.setMethodArgs(args);
        queryContext.setQueries(queries);

        boolean isGetResultSetMethod = GET_RESULTSET_METHOD.equals(methodName);
        boolean performQueryListener = !isGetGeneratedKeysMethod && !isGetResultSetMethod;

        if (performQueryListener) {
            listener.beforeQuery(queryContext);
        }

        final long startNanos = System.nanoTime();

        // Invoke method on original Statement.
        try {

            Object retVal;
            try {
                retVal = proceedExecution(method, this.statement, args, methodContext, performQueryListener ? queryContext : null);  // query context only for executions
            } catch (Throwable ex) {
                queryContext.setElapsedTime(Duration.ofNanos(System.nanoTime() - startNanos));
                queryContext.setThrowable(ex);
                queryContext.setSuccess(false);
                throw ex;
            }

            final Duration elapsedTime = Duration.ofNanos(System.nanoTime() - startNanos);


            // method that returns ResultSet but exclude "getGeneratedKeys()"
            final boolean isResultSetReturningMethod = !isGetGeneratedKeysMethod && METHODS_TO_RETURN_RESULTSET.contains(methodName);

            final boolean isCreateGeneratedKeysProxy = isGetGeneratedKeysMethod && this.proxyConfig.isGeneratedKeysProxyEnabled();
            final boolean isCreateResultSetProxy = (retVal != null && isResultSetReturningMethod && this.proxyConfig.isResultSetProxyEnabled());

            // create proxy for returned ResultSet
            if (isCreateGeneratedKeysProxy) {
                retVal = JdbcProxies.createGeneratedKeys(driverResult((ResultSet) retVal, method),
                        this.lastQueries, this.connectionInfo, (Statement) proxy, this.proxyConfig);
            } else if (isCreateResultSetProxy) {
                retVal = JdbcProxies.createResultSet(castToNonNull((ResultSet) retVal),  // checked non-null above
                        this.lastQueries, this.connectionInfo, (Statement) proxy, this.proxyConfig);
            }


            // cache generated-keys ResultSet if auto-retrieval is enabled
            if (this.proxyConfig.isAutoRetrieveGeneratedKeys()) {

                if (isGetGeneratedKeysMethod) {
                    this.generatedKeys = (ResultSet) retVal;  // result may be proxied
                } else {

                    // for query execution methods:
                    //   execute(), executeUpdate(), executeLargeUpdate(), or executeBatch() or executeLargeBatch()
                    if (GeneratedKeysUtils.isMethodToRetrieveGeneratedKeys(method)) {

                        boolean isTypeStatement = StatementType.STATEMENT == this.statementType;

                        boolean retrieveGeneratedKey;
                        if (isBatchExecution) {
                            if (isTypeStatement) {
                                // batch execution for statement: determined by configuration
                                retrieveGeneratedKey = this.proxyConfig.isRetrieveGeneratedKeysForBatchStatement();
                            } else {
                                // batch execution for prepared or callable: determined by constructor AND configuration
                                retrieveGeneratedKey = this.generateKey && this.proxyConfig.isRetrieveGeneratedKeysForBatchPreparedOrCallable();
                            }
                        } else {
                            if (isTypeStatement) {
                                // execution for statement: determined by method parameter
                                // Statement#[execute|executeUpdate|executeLargeUpdate] with int, int[], or String[] in second arg.
                                retrieveGeneratedKey = GeneratedKeysUtils.isAutoGenerateEnabledParameters(args);
                            } else {
                                // execution for prepared or callable: determined at creation of prepared/callable
                                retrieveGeneratedKey = this.generateKey;
                            }
                        }

                        if (retrieveGeneratedKey) {
                            ResultSet generatedKeysResultSet = this.statement.getGeneratedKeys();  // auto retrieve generated-keys
                            if (this.proxyConfig.isGeneratedKeysProxyEnabled()) {
                                generatedKeysResultSet = JdbcProxies.createGeneratedKeys(generatedKeysResultSet, this.lastQueries, this.connectionInfo, (Statement) proxy, this.proxyConfig);
                            }
                            this.generatedKeys = generatedKeysResultSet;  // cache generated-keys
                        }
                    }
                }
            }

            queryContext.setResult(retVal);
            queryContext.setGeneratedKeys(this.generatedKeys);
            queryContext.setElapsedTime(elapsedTime);
            queryContext.setSuccess(true);

            return retVal;
        } finally {

            if (performQueryListener) {
                try {
                    listener.afterQuery(queryContext);
                } catch (Throwable listenerException) {
                    final Throwable thrown = queryContext.getThrowable();
                    if (thrown == null) {
                        throw listenerException;
                    }
                    // keep the JDBC exception; the listener's exception must not hide it
                    if (listenerException != thrown) {
                        thrown.addSuppressed(listenerException);
                    }
                }
            }

            // auto-close the auto-retrieved generated keys. result of "getGeneratedKeys()" should not be affected.
            if (!isGetGeneratedKeysMethod && this.proxyConfig.isAutoCloseGeneratedKeys()
                    && this.generatedKeys != null && !this.generatedKeys.isClosed()) {
                this.generatedKeys.close();
                this.generatedKeys = null;
            }

        }
    }


    private void transformParameters(ParameterTransformer parameterTransformer, PreparedStatement ps, boolean isBatch, int count) throws SQLException, IllegalAccessException, InvocationTargetException {

        // transform parameters
        final ParameterReplacer parameterReplacer = new ParameterReplacer(this.parameters);
        final TransformInfo transformInfo = new TransformInfo(ps.getClass(), this.connectionInfo.getDataSourceName(), castToNonNull(this.query), isBatch, count);
        parameterTransformer.transformParameters(parameterReplacer, transformInfo);

        if (parameterReplacer.isModified()) {

            ps.clearParameters();  // clear existing parameters

            // re-set parameters
            Map<ParameterKey, ParameterSetOperation> modifiedParameters = parameterReplacer.getModifiedParameters();
            for (ParameterSetOperation operation : modifiedParameters.values()) {
                final Method paramMethod = operation.getMethod();
                final @Nullable Object[] paramArgs = operation.getArgs();
                paramMethod.invoke(ps, paramArgs);
            }

            // replace
            this.parameters = modifiedParameters;
        }
    }



}
