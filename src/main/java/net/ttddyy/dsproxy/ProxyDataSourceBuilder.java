package net.ttddyy.dsproxy;

import org.jspecify.annotations.Nullable;

import net.ttddyy.dsproxy.count.DataSourceQueryCounter;
import net.ttddyy.dsproxy.count.QueryCountListener;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import net.ttddyy.dsproxy.count.QueryTypeDetector;
import net.ttddyy.dsproxy.count.QueryUtils;
import net.ttddyy.dsproxy.listener.ResultRowContext;
import net.ttddyy.dsproxy.listener.logging.TracingMethodListener;
import net.ttddyy.dsproxy.listener.logging.QueryLogFormatter;
import net.ttddyy.dsproxy.listener.logging.QueryLoggingListener;
import net.ttddyy.dsproxy.listener.logging.SlowQueryLoggingListener;
import net.ttddyy.dsproxy.internal.JdbcProxies;
import net.ttddyy.dsproxy.transform.ParameterTransformer;
import net.ttddyy.dsproxy.transform.QueryTransformer;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.time.Duration;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Builder for a proxy {@link DataSource}.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.3
 */
public class ProxyDataSourceBuilder {

    private @Nullable DataSource dataSource;
    private @Nullable String dataSourceName;

    // For building TracingMethodListener
    private boolean createTracingMethodListener;
    private TracingMethodListener.@Nullable TracingCondition tracingCondition;
    private TracingMethodListener.@Nullable TracingMessageConsumer tracingMessageConsumer;

    // For building the query logging listeners
    private QueryLoggingListener.@Nullable Builder queryLogging;
    private QueryLoggingListener.@Nullable Builder slowQueryLogging;
    private SlowQueryLoggingListener.@Nullable Builder slowQueryDuringExecutionLogging;
    private @Nullable QueryLogFormatter queryLogFormatter;


    private boolean countQuery;
    private @Nullable DataSourceQueryCounter queryCounter;
    private QueryTypeDetector queryTypeDetector = QueryUtils::getQueryType;

    private boolean retrieveIsolation;
    // all explicitly registered listeners in call order
    private List<ProxyDataSourceListener> registeredListeners = new ArrayList<>();
    private final List<JdbcInterceptor> interceptors = new ArrayList<>();

    private @Nullable ParameterTransformer parameterTransformer;
    private @Nullable QueryTransformer queryTransformer;

    private @Nullable JdbcProxyFactory jdbcProxyFactory;
    private @Nullable ConnectionIdManager connectionIdManager;

    private @Nullable ResultSetProxyHandlerFactory resultSetProxyHandlerFactory;

    private boolean autoRetrieveGeneratedKeys;
    private @Nullable Boolean retrieveGeneratedKeysForBatchStatement;
    private @Nullable Boolean retrieveGeneratedKeysForBatchPreparedOrCallable;
    private boolean autoCloseGeneratedKeys;
    private @Nullable ResultSetProxyHandlerFactory generatedKeysProxyHandlerFactory;

    public static ProxyDataSourceBuilder create() {
        return new ProxyDataSourceBuilder();
    }

    public static ProxyDataSourceBuilder create(DataSource dataSource) {
        return new ProxyDataSourceBuilder(dataSource);
    }

    public static ProxyDataSourceBuilder create(String dataSourceName, DataSource dataSource) {
        return new ProxyDataSourceBuilder(dataSource).name(dataSourceName);
    }

    public ProxyDataSourceBuilder() {
    }

    public ProxyDataSourceBuilder(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * Sets the actual data source.
     *
     * @param dataSource actual data source
     * @return builder
     */
    public ProxyDataSourceBuilder dataSource(DataSource dataSource) {
        this.dataSource = dataSource;
        return this;
    }

    /**
     * Log each executed query to the {@link System.Logger} named
     * {@code net.ttddyy.dsproxy.listener.logging.QueryLoggingListener} at {@link System.Logger.Level#DEBUG}.
     * Calling any {@code logQuery*} method again replaces the earlier target.
     *
     * @return builder
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder logQuery() {
        this.queryLogging = QueryLoggingListener.builder();
        return this;
    }

    /**
     * Log each executed query to the given {@link System.Logger} at the given level.
     *
     * @param logger logger to write to
     * @param level  level to log at; nothing is formatted when the logger is not loggable at it
     * @return builder
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder logQuery(System.Logger logger, System.Logger.Level level) {
        this.queryLogging = QueryLoggingListener.builder().logger(logger, level);
        return this;
    }

    /**
     * Log each executed query to a custom sink, for example {@code logQuery(log::debug, log::isDebugEnabled)}.
     *
     * @param sink    receives each formatted entry
     * @param enabled checked before filtering and formatting; give a real check so disabled logging formats nothing
     * @return builder
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder logQuery(Consumer<String> sink, BooleanSupplier enabled) {
        this.queryLogging = QueryLoggingListener.builder().sink(sink, enabled);
        return this;
    }

    /**
     * Log each executed query to {@code System.out}.
     *
     * @return builder
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder logQueryToSysOut() {
        this.queryLogging = QueryLoggingListener.builder().systemOut();
        return this;
    }

    /**
     * Log queries whose execution took at least the threshold, after they finish, to the {@link System.Logger} named
     * {@code net.ttddyy.dsproxy.listener.logging.SlowQueryLoggingListener} at {@link System.Logger.Level#WARNING}.
     * The entry has the actual elapsed time and the result and success status; no extra thread is used.
     * A query that never returns is not reported: to detect queries that are still running after the threshold, use
     * {@link #logSlowQueryDuringExecution(Duration)}. Both can be used together.
     * Calling {@code logSlowQuery} or {@code logSlowQueryToSysOut} again replaces the earlier target; it does not
     * affect {@code logSlowQueryDuringExecution*}.
     *
     * @param threshold queries that took at least this long are logged; must be positive
     * @return builder
     * @throws IllegalArgumentException if the threshold is not positive
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder logSlowQuery(Duration threshold) {
        this.slowQueryLogging = slowQueryAfterExecution(threshold);
        return this;
    }

    /**
     * Log queries that took at least the threshold, after they finish, to the given {@link System.Logger} at the given
     * level. See {@link #logSlowQuery(Duration)}; for during execution, see
     * {@link #logSlowQueryDuringExecution(Duration, System.Logger, System.Logger.Level)}.
     *
     * @param threshold queries that took at least this long are logged; must be positive
     * @param logger    logger to write to
     * @param level     level to log at
     * @return builder
     * @throws IllegalArgumentException if the threshold is not positive
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder logSlowQuery(Duration threshold, System.Logger logger, System.Logger.Level level) {
        this.slowQueryLogging = slowQueryAfterExecution(threshold).logger(logger, level);
        return this;
    }

    /**
     * Log queries that took at least the threshold, after they finish, to a custom sink. See
     * {@link #logSlowQuery(Duration)}; for during execution, see
     * {@link #logSlowQueryDuringExecution(Duration, Consumer, BooleanSupplier)}.
     *
     * @param threshold queries that took at least this long are logged; must be positive
     * @param sink      receives each formatted entry
     * @param enabled   checked before filtering and formatting
     * @return builder
     * @throws IllegalArgumentException if the threshold is not positive
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder logSlowQuery(Duration threshold, Consumer<String> sink, BooleanSupplier enabled) {
        this.slowQueryLogging = slowQueryAfterExecution(threshold).sink(sink, enabled);
        return this;
    }

    /**
     * Log queries that took at least the threshold, after they finish, to {@code System.out}. See
     * {@link #logSlowQuery(Duration)}; for during execution, see {@link #logSlowQueryDuringExecutionToSysOut(Duration)}.
     *
     * @param threshold queries that took at least this long are logged; must be positive
     * @return builder
     * @throws IllegalArgumentException if the threshold is not positive
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder logSlowQueryToSysOut(Duration threshold) {
        this.slowQueryLogging = slowQueryAfterExecution(threshold).systemOut();
        return this;
    }

    private static QueryLoggingListener.Builder slowQueryAfterExecution(Duration threshold) {
        if (threshold == null || threshold.isZero() || threshold.isNegative()) {
            throw new IllegalArgumentException("threshold must be positive: " + threshold);
        }
        return QueryLoggingListener.builder()
                .logger(System.getLogger(SlowQueryLoggingListener.class.getName()), System.Logger.Level.WARNING)
                .filter(c -> c.getElapsedTime().compareTo(threshold) >= 0);
    }

    /**
     * Log queries that are still running after the threshold, while they run, with {@link SlowQueryLoggingListener},
     * to the {@link System.Logger} named {@code net.ttddyy.dsproxy.listener.logging.SlowQueryLoggingListener} at
     * {@link System.Logger.Level#WARNING}. A check is scheduled for every query and runs on a separate thread; the entry
     * has the elapsed time at the check and no result. Use this to detect queries that hang or never return; otherwise
     * {@link #logSlowQuery(Duration)} is cheaper. Both can be used together.
     * Calling any {@code logSlowQueryDuringExecution*} method again replaces the earlier target.
     *
     * @param threshold time after which a still-running query is reported; must be positive
     * @return builder
     * @throws IllegalArgumentException if the threshold is not positive
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder logSlowQueryDuringExecution(Duration threshold) {
        this.slowQueryDuringExecutionLogging = SlowQueryLoggingListener.builder().threshold(threshold);
        return this;
    }

    /**
     * Log queries that are still running after the threshold to the given {@link System.Logger} at the given level.
     * See {@link #logSlowQueryDuringExecution(Duration)}.
     *
     * @param threshold time after which a still-running query is reported; must be positive
     * @param logger    logger to write to
     * @param level     level to log at
     * @return builder
     * @throws IllegalArgumentException if the threshold is not positive
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder logSlowQueryDuringExecution(Duration threshold, System.Logger logger, System.Logger.Level level) {
        this.slowQueryDuringExecutionLogging = SlowQueryLoggingListener.builder().threshold(threshold).logger(logger, level);
        return this;
    }

    /**
     * Log queries that are still running after the threshold to a custom sink.
     * See {@link #logSlowQueryDuringExecution(Duration)}.
     *
     * @param threshold time after which a still-running query is reported; must be positive
     * @param sink      receives each formatted entry
     * @param enabled   checked before filtering and formatting
     * @return builder
     * @throws IllegalArgumentException if the threshold is not positive
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder logSlowQueryDuringExecution(Duration threshold, Consumer<String> sink, BooleanSupplier enabled) {
        this.slowQueryDuringExecutionLogging = SlowQueryLoggingListener.builder().threshold(threshold).sink(sink, enabled);
        return this;
    }

    /**
     * Log queries that are still running after the threshold to {@code System.out}.
     * See {@link #logSlowQueryDuringExecution(Duration)}.
     *
     * @param threshold time after which a still-running query is reported; must be positive
     * @return builder
     * @throws IllegalArgumentException if the threshold is not positive
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder logSlowQueryDuringExecutionToSysOut(Duration threshold) {
        this.slowQueryDuringExecutionLogging = SlowQueryLoggingListener.builder().threshold(threshold).systemOut();
        return this;
    }

    /**
     * Set the formatter used by the {@link #logQuery()}, {@link #logSlowQuery(Duration)} and
     * {@link #logSlowQueryDuringExecution(Duration)} listeners, whichever order they are configured in. For example
     * {@code QueryLogFormatter.json()} or {@code QueryLogFormatter.builder().without(Field.BATCH_SIZE).build()}.
     *
     * @param formatter formatter to use
     * @return builder
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder queryLogFormatter(QueryLogFormatter formatter) {
        this.queryLogFormatter = Objects.requireNonNull(formatter, "formatter");
        return this;
    }

    /**
     * Enable query counting. Queries are counted into any open {@link net.ttddyy.dsproxy.count.QueryCounter} scope.
     * Without this, {@code QueryCounter} scopes see 0 for this DataSource.
     *
     * @return builder
     */
    public ProxyDataSourceBuilder countQuery() {
        this.countQuery = true;
        return this;
    }

    /**
     * Enable query counting, and also count every query, from any thread, into the given counter.
     * Calling it again replaces the counter.
     *
     * @param counter counter owned by the caller
     * @return builder
     */
    public ProxyDataSourceBuilder countQuery(DataSourceQueryCounter counter) {
        this.countQuery = true;
        this.queryCounter = counter;
        return this;
    }

    /**
     * Set how query counting classifies queries. Default is {@link QueryUtils#getQueryType(String)}.
     * Has no effect unless {@link #countQuery()} or {@link #countQuery(DataSourceQueryCounter)} is also called.
     *
     * @param queryTypeDetector detector
     * @return builder
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder queryTypeDetector(QueryTypeDetector queryTypeDetector) {
        this.queryTypeDetector = queryTypeDetector;
        return this;
    }

    /**
     * Register given {@link ProxyDataSourceListener}. Registered listeners and lambda shortcuts run in call order and
     * outermost; built-in logging, slow-query, counting and tracing ({@code traceMethods}) listeners run innermost, so
     * they run inside scopes your listeners open (for example a tracing observation). Listeners nest: before callbacks
     * run in registration order, after callbacks in reverse; see
     * {@link net.ttddyy.dsproxy.listener.CompositeProxyDataSourceListener} for the order and exception rules.
     *
     * @param listener a listener to register
     * @return builder
     */
    public ProxyDataSourceBuilder listener(ProxyDataSourceListener listener) {
        this.registeredListeners.add(listener);
        return this;
    }

    /**
     * Register a {@link JdbcInterceptor} around the driver calls of the proxies. Interceptors run in call order, the
     * first registered outermost.
     *
     * @param interceptor an interceptor to register
     * @return builder
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder interceptor(JdbcInterceptor interceptor) {
        this.interceptors.add(interceptor);
        return this;
    }

    /**
     * Register given listeners, in iteration order, as if {@link #listener(ProxyDataSourceListener)} were called for
     * each. Useful with an injected {@code List<ProxyDataSourceListener>}.
     *
     * @param listeners listeners to register
     * @return builder
     * @see #listener(ProxyDataSourceListener)
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder listeners(Collection<? extends ProxyDataSourceListener> listeners) {
        this.registeredListeners.addAll(listeners);
        return this;
    }

    /**
     * Add a listener that performs given lambda on {@link ProxyDataSourceListener#beforeQuery(QueryExecutionContext)}.
     *
     * @param callback a lambda function executed on {@link ProxyDataSourceListener#beforeQuery(QueryExecutionContext)}
     * @return builder
     * @since 1.4.3
     */
    public ProxyDataSourceBuilder beforeQuery(final Consumer<QueryExecutionContext> callback) {
        this.registeredListeners.add(new ProxyDataSourceListener() {
            @Override
            public void beforeQuery(QueryExecutionContext context) {
                callback.accept(context);
            }
        });
        return this;
    }

    /**
     * Add a listener that performs given lambda on {@link ProxyDataSourceListener#afterQuery(QueryExecutionContext)}.
     *
     * @param callback a lambda function executed on {@link ProxyDataSourceListener#afterQuery(QueryExecutionContext)}
     * @return builder
     * @since 1.4.3
     */
    public ProxyDataSourceBuilder afterQuery(final Consumer<QueryExecutionContext> callback) {
        this.registeredListeners.add(new ProxyDataSourceListener() {
            @Override
            public void afterQuery(QueryExecutionContext context) {
                callback.accept(context);
            }
        });
        return this;
    }

    /**
     * Sets the data source name.
     *
     * @param dataSourceName data source name
     * @return builder
     */
    public ProxyDataSourceBuilder name(String dataSourceName) {
        this.dataSourceName = dataSourceName;
        return this;
    }

    /**
     * Register {@link net.ttddyy.dsproxy.transform.QueryTransformer}.
     *
     * @param queryTransformer a query-transformer to register
     * @return builder
     */
    public ProxyDataSourceBuilder queryTransformer(QueryTransformer queryTransformer) {
        this.queryTransformer = queryTransformer;
        return this;
    }

    /**
     * Register {@link net.ttddyy.dsproxy.transform.ParameterTransformer}.
     *
     * @param parameterTransformer a query-parameter-transformer to register
     * @return builder
     */
    public ProxyDataSourceBuilder parameterTransformer(ParameterTransformer parameterTransformer) {
        this.parameterTransformer = parameterTransformer;
        return this;
    }

    /**
     * Retrieve the isolation level from the connection. To log it, add {@code Field.ISOLATION} via
     * {@code queryLogFormatter(QueryLogFormatter.builder().fields(...))}.
     *
     * @return builder
     * @since 1.10
     */
    public ProxyDataSourceBuilder retrieveIsolation() {
        this.retrieveIsolation = true;
        return this;
    }

    /**
     * Register {@link JdbcProxyFactory}.
     *
     * @param jdbcProxyFactory a JdbcProxyFactory to register
     * @return builder
     * @since 1.4.2
     */
    public ProxyDataSourceBuilder jdbcProxyFactory(JdbcProxyFactory jdbcProxyFactory) {
        this.jdbcProxyFactory = jdbcProxyFactory;
        return this;
    }

    /**
     * Register {@link ConnectionIdManager}.
     *
     * @param connectionIdManager a ConnectionIdManager to register
     * @return builder
     * @since 1.4.2
     */
    public ProxyDataSourceBuilder connectionIdManager(ConnectionIdManager connectionIdManager) {
        this.connectionIdManager = connectionIdManager;
        return this;
    }

    /**
     * Enables result set proxying.
     *
     * When enabled, returned {@link ResultSet} instances are proxied (for example, those returned by
     * {@link Statement#executeQuery(String)}).
     *
     * @return builder
     * @since 1.4.3
     */
    public ProxyDataSourceBuilder proxyResultSet() {
        this.resultSetProxyHandlerFactory = ResultSetProxyHandlerFactory.DEFAULT;
        return this;
    }

    /**
     * Enables result set proxying with the specified proxy handler factory.
     *
     * @return builder
     * @since 1.4.3
     */
    public ProxyDataSourceBuilder proxyResultSet(ResultSetProxyHandlerFactory factory) {
        this.resultSetProxyHandlerFactory = factory;
        return this;
    }

    /**
     * Enables {@link java.sql.ResultSet} proxying for generated keys (for example, those returned by
     * {@link Statement#getGeneratedKeys()}).
     *
     * @return builder
     * @since 1.4.5
     */
    public ProxyDataSourceBuilder proxyGeneratedKeys() {
        this.generatedKeysProxyHandlerFactory = ResultSetProxyHandlerFactory.DEFAULT;
        return this;
    }

    /**
     * Enable {@link java.sql.ResultSet} proxy for generated keys with given proxy handler factory.
     *
     * @return builder
     * @since 1.4.5
     */
    public ProxyDataSourceBuilder proxyGeneratedKeys(ResultSetProxyHandlerFactory factory) {
        this.generatedKeysProxyHandlerFactory = factory;
        return this;
    }

    /**
     * Enable {@link java.sql.ResultSet} proxy for generated keys that allows repeatable read.
     *
     * @return builder
     * @since 1.4.5
     */
    public ProxyDataSourceBuilder repeatableReadGeneratedKeys() {
        this.generatedKeysProxyHandlerFactory = ResultSetProxyHandlerFactory.REPEATABLE_READ;
        return this;
    }

    /**
     * Enables automatic retrieval of generated keys.
     *
     * <p>When enabled, the proxy always calls {@link Statement#getGeneratedKeys()} after query execution.
     * The retrieved {@link java.sql.ResultSet} is available via {@link QueryExecutionContext#getGeneratedKeys()}.
     *
     * <p>When this configuration is combined with {@link #proxyGeneratedKeys(ResultSetProxyHandlerFactory)}, the proxied
     * {@link java.sql.ResultSet} will be returned from {@link QueryExecutionContext#getGeneratedKeys()}.
     *
     * <p>When the {@code autoClose} parameter is {@code true}, datasource-proxy closes the generated-keys
     * {@link java.sql.ResultSet} after invoking {@link ProxyDataSourceListener#afterQuery(QueryExecutionContext)}.
     * This behavior may not be ideal if an upper layer, such as an ORM or application code, needs to access the
     * generated keys because the result set is already closed when it tries to access them.
     *
     * <p>To support such a use case, specify {@link ResultSetProxyHandlerFactory#REPEATABLE_READ} and set
     * {@code autoClose=false}. This way, even if your {@link ProxyDataSourceListener} has accessed the generated keys,
     * they remain readable in the upper layers of the code, and those layers can close the generated-keys result set.
     *
     * @param autoClose set {@code true} to close the generated-keys {@link java.sql.ResultSet} after query listener execution
     * @return builder
     * @since 1.4.5
     */
    public ProxyDataSourceBuilder autoRetrieveGeneratedKeys(boolean autoClose) {
        this.autoRetrieveGeneratedKeys = true;
        this.autoCloseGeneratedKeys = autoClose;
        return this;
    }

    /**
     * Enables automatic retrieval of generated keys using a proxy created by the specified factory.
     *
     * <p>See {@link #autoRetrieveGeneratedKeys(boolean)} for details.
     *
     * @param autoClose set {@code true} to close the generated-keys {@link java.sql.ResultSet} after query listener execution
     * @param factory   factory that creates a generated-keys proxy
     * @return builder
     * @since 1.4.5
     */
    public ProxyDataSourceBuilder autoRetrieveGeneratedKeys(boolean autoClose, ResultSetProxyHandlerFactory factory) {
        this.autoRetrieveGeneratedKeys = true;
        this.autoCloseGeneratedKeys = autoClose;
        this.generatedKeysProxyHandlerFactory = factory;
        return this;
    }

    /**
     * Enables automatic retrieval of generated keys using {@link ResultSetProxyHandlerFactory#REPEATABLE_READ}.
     *
     * <p>See {@link #autoRetrieveGeneratedKeys(boolean)} for details.
     *
     * @param autoClose set {@code true} to close the generated-keys {@link java.sql.ResultSet} after query listener execution
     * @return builder
     * @since 1.4.5
     */
    public ProxyDataSourceBuilder autoRetrieveGeneratedKeysWithRepeatableReadProxy(boolean autoClose) {
        this.autoRetrieveGeneratedKeys = true;
        this.autoCloseGeneratedKeys = autoClose;
        this.generatedKeysProxyHandlerFactory = ResultSetProxyHandlerFactory.REPEATABLE_READ;
        return this;
    }

    /**
     * Configures generated-key retrieval for batch statements and prepared/callable statements when automatic
     * retrieval is enabled.
     *
     * Since the JDBC specification leaves generated-key creation for batch executions to the driver implementation,
     * this method controls whether to automatically retrieve generated keys for batch executions of {@link Statement} and
     * {@link java.sql.PreparedStatement} / {@link java.sql.CallableStatement}.
     * This setting is effective only when automatic generated-key retrieval is enabled.
     *
     * The default is {@code false} for {@link Statement} and {@code true} for {@link java.sql.PreparedStatement}
     * and {@link java.sql.CallableStatement}.
     *
     * @param forStatement          for {@link Statement}
     * @param forPreparedOrCallable for {@link java.sql.PreparedStatement} and {@link java.sql.CallableStatement}
     * @return builder
     * @since 1.4.6
     */
    public ProxyDataSourceBuilder retrieveGeneratedKeysForBatch(boolean forStatement, boolean forPreparedOrCallable) {
        this.retrieveGeneratedKeysForBatchStatement = forStatement;
        this.retrieveGeneratedKeysForBatchPreparedOrCallable = forPreparedOrCallable;
        return this;
    }


    /**
     * Enables result set proxying that allows repeatable reads.
     *
     * <p>Equivalent to {@code proxyResultSet(ResultSetProxyHandlerFactory.REPEATABLE_READ)}.
     *
     * @return builder
     * @since 1.4.3
     */
    public ProxyDataSourceBuilder repeatableReadResultSet() {
        this.resultSetProxyHandlerFactory = ResultSetProxyHandlerFactory.REPEATABLE_READ;
        return this;
    }

    /**
     * Add a listener that performs given lambda on {@link ProxyDataSourceListener#beforeMethod(MethodExecutionContext)}.
     *
     * @param callback a lambda function executed on {@link ProxyDataSourceListener#beforeMethod(MethodExecutionContext)}
     * @return builder
     * @since 1.4.3
     */
    public ProxyDataSourceBuilder beforeMethod(final Consumer<MethodExecutionContext> callback) {
        this.registeredListeners.add(new ProxyDataSourceListener() {
            @Override
            public void beforeMethod(MethodExecutionContext context) {
                callback.accept(context);
            }
        });
        return this;
    }

    /**
     * Add a listener that performs given lambda on {@link ProxyDataSourceListener#afterMethod(MethodExecutionContext)}.
     *
     * @param callback a lambda function executed on {@link ProxyDataSourceListener#afterMethod(MethodExecutionContext)}
     * @return builder
     * @since 1.4.3
     */
    public ProxyDataSourceBuilder afterMethod(final Consumer<MethodExecutionContext> callback) {
        this.registeredListeners.add(new ProxyDataSourceListener() {
            @Override
            public void afterMethod(MethodExecutionContext context) {
                callback.accept(context);
            }
        });
        return this;
    }

    /**
     * Add a listener that performs given lambda on {@link ProxyDataSourceListener#eachResultRow(ResultRowContext)}.
     *
     * @param callback a lambda function executed on {@link ProxyDataSourceListener#eachResultRow(ResultRowContext)}
     * @return builder
     * @since 2.0.0
     */
    public ProxyDataSourceBuilder eachResultRow(final Consumer<ResultRowContext> callback) {
        this.registeredListeners.add(new ProxyDataSourceListener() {
            @Override
            public void eachResultRow(ResultRowContext context) {
                callback.accept(context);
            }
        });
        return this;
    }

    /**
     * Enable {@link TracingMethodListener}.
     *
     * @return builder
     * @since 1.4.4
     */
    public ProxyDataSourceBuilder traceMethods() {
        this.createTracingMethodListener = true;
        return this;
    }

    /**
     * Enables {@link TracingMethodListener} with a consumer that receives trace messages.
     *
     * @param messageConsumer consumer that receives trace messages
     * @return builder
     * @since 1.4.4
     */
    public ProxyDataSourceBuilder traceMethods(TracingMethodListener.TracingMessageConsumer messageConsumer) {
        this.createTracingMethodListener = true;
        this.tracingMessageConsumer = messageConsumer;
        return this;
    }

    /**
     * Enables {@link TracingMethodListener}.
     *
     * <p>When the given condition returns {@code true}, a trace message is logged.
     * Use the condition to dynamically turn tracing on or off.
     *
     * @param condition condition that determines whether tracing is enabled
     * @return builder
     * @since 1.4.4
     */
    public ProxyDataSourceBuilder traceMethodsWhen(TracingMethodListener.TracingCondition condition) {
        this.createTracingMethodListener = true;
        this.tracingCondition = condition;
        return this;
    }

    /**
     * Enables {@link TracingMethodListener}.
     *
     * <p>When the given condition returns {@code true}, a trace message is logged.
     * Use the condition to dynamically turn tracing on or off.
     * The message consumer receives a trace message that can be written to the console, a logger, or another destination.
     *
     * @param condition       condition that determines whether tracing is enabled
     * @param messageConsumer consumer that receives trace messages
     * @return builder
     * @since 1.4.4
     */
    public ProxyDataSourceBuilder traceMethodsWhen(TracingMethodListener.TracingCondition condition, TracingMethodListener.TracingMessageConsumer messageConsumer) {
        this.createTracingMethodListener = true;
        this.tracingCondition = condition;
        this.tracingMessageConsumer = messageConsumer;
        return this;
    }

    /**
     * Create a proxy {@link DataSource}.
     *
     * <p>Every {@link DataSource} method reaches the listeners' {@code beforeMethod} / {@code afterMethod}, except
     * {@code close()}, which is forwarded to the target (or what it wraps) without callbacks.
     * The returned object also implements {@link net.ttddyy.dsproxy.ProxyJdbcObject} and
     * {@link java.io.Closeable}.
     *
     * @return a proxy {@link DataSource}
     * @throws IllegalStateException if no {@link DataSource} was given
     */
    public DataSource build() {
        if (this.dataSource == null) {
            throw new IllegalStateException("dataSource is required");
        }
        ProxyConfig proxyConfig = buildProxyConfig();
        return JdbcProxies.createDataSource(this.dataSource, proxyConfig);
    }

    /**
     * Build a proxy for a single {@link Connection}, for example one obtained from {@link java.sql.DriverManager}.
     * The configuration is the same as {@link #build()}, and the proxy behaves like a connection obtained from the
     * proxy {@code DataSource}: it gets a connection id from the configured {@link ConnectionIdManager} (released on
     * {@code close()}), the configured data source name, and the isolation level when {@link #retrieveIsolation()}
     * is set. No {@link DataSource} needs to be given.
     *
     * @param connection the connection to proxy
     * @return a proxy {@code Connection}; it also implements {@link ProxyJdbcObject}
     * @throws DataSourceProxyException if the isolation level cannot be retrieved
     * @since 2.0.0
     */
    public Connection buildConnection(Connection connection) {
        ProxyConfig proxyConfig = buildProxyConfig();
        try {
            ConnectionInfo connectionInfo = JdbcProxies.newConnectionInfo(connection, proxyConfig);
            return JdbcProxies.createConnection(connection, connectionInfo, proxyConfig);
        } catch (SQLException e) {
            throw new DataSourceProxyException("Failed to retrieve the connection's isolation level", e);
        }
    }

    private ProxyConfig buildProxyConfig() {

        // Query Logging Listeners
        List<ProxyDataSourceListener> listeners = new ArrayList<>();

        // query logging listeners
        if (this.queryLogging != null) {
            if (this.queryLogFormatter != null) {
                this.queryLogging.formatter(this.queryLogFormatter);
            }
            listeners.add(this.queryLogging.build());
        }
        if (this.slowQueryLogging != null) {
            if (this.queryLogFormatter != null) {
                this.slowQueryLogging.formatter(this.queryLogFormatter);
            }
            listeners.add(this.slowQueryLogging.build());
        }
        if (this.slowQueryDuringExecutionLogging != null) {
            if (this.queryLogFormatter != null) {
                this.slowQueryDuringExecutionLogging.formatter(this.queryLogFormatter);
            }
            listeners.add(this.slowQueryDuringExecutionLogging.build());
        }


        // countQuery listener
        if (this.countQuery) {
            listeners.add(new QueryCountListener(this.queryCounter, this.queryTypeDetector));
        }

        // tracing listener
        ProxyDataSourceListener tracingListener = null;
        if (this.createTracingMethodListener) {
            tracingListener = buildTracingMethodListener();
        }


        // build proxy config
        ProxyConfig.Builder proxyConfigBuilder = ProxyConfig.Builder.create();

        // explicitly registered listeners, in call order and outermost; built-ins run inside them
        for (ProxyDataSourceListener listener : this.registeredListeners) {
            proxyConfigBuilder.listener(listener);
        }
        for (ProxyDataSourceListener listener : listeners) {
            proxyConfigBuilder.listener(listener);
        }
        if (tracingListener != null) {
            proxyConfigBuilder.listener(tracingListener);
        }

        if (this.queryTransformer != null) {
            proxyConfigBuilder.queryTransformer(this.queryTransformer);
        }
        if (this.parameterTransformer != null) {
            proxyConfigBuilder.parameterTransformer(this.parameterTransformer);
        }


        // DataSource Name
        if (this.dataSourceName != null) {
            proxyConfigBuilder.dataSourceName(dataSourceName);
        }


        if (this.jdbcProxyFactory != null) {
            proxyConfigBuilder.jdbcProxyFactory(this.jdbcProxyFactory);
        } else {
            proxyConfigBuilder.jdbcProxyFactory(JdbcProxyFactory.DEFAULT);

        }

        if (this.connectionIdManager == null) {
            // created once, so repeated build()/buildConnection() calls on this builder share connection ids
            this.connectionIdManager = new DefaultConnectionIdManager();
        }
        proxyConfigBuilder.connectionIdManager(this.connectionIdManager);
        this.interceptors.forEach(proxyConfigBuilder::interceptor);

        // this can be null if creation of resultset proxy is disabled
        proxyConfigBuilder.resultSetProxyHandlerFactory(this.resultSetProxyHandlerFactory);

        // generated keys
        proxyConfigBuilder.autoRetrieveGeneratedKeys(this.autoRetrieveGeneratedKeys);
        if (this.retrieveGeneratedKeysForBatchStatement != null) {
            proxyConfigBuilder.retrieveGeneratedKeysForBatchStatement(this.retrieveGeneratedKeysForBatchStatement);
        }
        if (this.retrieveGeneratedKeysForBatchPreparedOrCallable != null) {
            proxyConfigBuilder.retrieveGeneratedKeysForBatchPreparedOrCallable(this.retrieveGeneratedKeysForBatchPreparedOrCallable);
        }
        proxyConfigBuilder.autoCloseGeneratedKeys(this.autoCloseGeneratedKeys);
        // this can be null if creation of generated keys proxy is disabled
        proxyConfigBuilder.generatedKeysProxyHandlerFactory(this.generatedKeysProxyHandlerFactory);

        proxyConfigBuilder.retrieveIsolationLevel(this.retrieveIsolation);

        return proxyConfigBuilder.build();
    }

    private TracingMethodListener buildTracingMethodListener() {
        TracingMethodListener listener = new TracingMethodListener();
        if (this.tracingMessageConsumer != null) {
            listener.setTracingMessageConsumer(this.tracingMessageConsumer);
        }
        if (this.tracingCondition != null) {
            listener.setTracingCondition(this.tracingCondition);
        }
        return listener;
    }

}
