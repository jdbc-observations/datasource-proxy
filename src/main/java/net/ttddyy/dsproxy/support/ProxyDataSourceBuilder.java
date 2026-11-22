package net.ttddyy.dsproxy.support;

import org.jspecify.annotations.Nullable;

import net.ttddyy.dsproxy.ConnectionIdManager;
import net.ttddyy.dsproxy.DataSourceQueryCounter;
import net.ttddyy.dsproxy.QueryCountListener;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import net.ttddyy.dsproxy.listener.QueryTypeDetector;
import net.ttddyy.dsproxy.listener.QueryUtils;
import net.ttddyy.dsproxy.listener.ResultRowContext;
import net.ttddyy.dsproxy.listener.TracingMethodListener;
import net.ttddyy.dsproxy.listener.logging.QueryLogFormatter;
import net.ttddyy.dsproxy.listener.logging.QueryLoggingListener;
import net.ttddyy.dsproxy.listener.logging.SlowQueryLoggingListener;
import net.ttddyy.dsproxy.proxy.DefaultConnectionIdManager;
import net.ttddyy.dsproxy.proxy.JdbcProxyFactory;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.proxy.RepeatableReadResultSetProxyLogicFactory;
import net.ttddyy.dsproxy.proxy.ResultSetProxyLogicFactory;
import net.ttddyy.dsproxy.transform.ParameterTransformer;
import net.ttddyy.dsproxy.transform.QueryTransformer;

import javax.sql.DataSource;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.time.Duration;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Builder for {@link net.ttddyy.dsproxy.support.ProxyDataSource}.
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
    private SlowQueryLoggingListener.@Nullable Builder slowQueryLogging;
    private @Nullable QueryLogFormatter queryLogFormatter;


    private boolean countQuery;
    private @Nullable DataSourceQueryCounter queryCounter;
    private QueryTypeDetector queryTypeDetector = QueryUtils::getQueryType;

    private boolean retrieveIsolation;
    // all explicitly registered listeners in call order
    private List<ProxyDataSourceListener> registeredListeners = new ArrayList<ProxyDataSourceListener>();

    private @Nullable ParameterTransformer parameterTransformer;
    private @Nullable QueryTransformer queryTransformer;

    private @Nullable JdbcProxyFactory jdbcProxyFactory;
    private @Nullable ConnectionIdManager connectionIdManager;

    private @Nullable ResultSetProxyLogicFactory resultSetProxyLogicFactory;

    private boolean autoRetrieveGeneratedKeys;
    private @Nullable Boolean retrieveGeneratedKeysForBatchStatement;
    private @Nullable Boolean retrieveGeneratedKeysForBatchPreparedOrCallable;
    private boolean autoCloseGeneratedKeys;
    private @Nullable ResultSetProxyLogicFactory generatedKeysProxyLogicFactory;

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
     * @since 2.0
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
     * @since 2.0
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
     * @since 2.0
     */
    public ProxyDataSourceBuilder logQuery(Consumer<String> sink, BooleanSupplier enabled) {
        this.queryLogging = QueryLoggingListener.builder().sink(sink, enabled);
        return this;
    }

    /**
     * Log each executed query to {@code System.out}.
     *
     * @return builder
     * @since 2.0
     */
    public ProxyDataSourceBuilder logQueryToSysOut() {
        this.queryLogging = QueryLoggingListener.builder().systemOut();
        return this;
    }

    /**
     * Log queries that run longer than the threshold to the {@link System.Logger} named
     * {@code net.ttddyy.dsproxy.listener.logging.SlowQueryLoggingListener} at {@link System.Logger.Level#WARNING}.
     * Calling any {@code logSlowQuery*} method again replaces the earlier target.
     *
     * @param threshold time after which a still-running query is reported; must be positive
     * @return builder
     * @throws IllegalArgumentException if the threshold is not positive
     * @since 2.0
     */
    public ProxyDataSourceBuilder logSlowQuery(Duration threshold) {
        this.slowQueryLogging = SlowQueryLoggingListener.builder().threshold(threshold);
        return this;
    }

    /**
     * Log slow queries to the given {@link System.Logger} at the given level.
     *
     * @param threshold time after which a still-running query is reported; must be positive
     * @param logger    logger to write to
     * @param level     level to log at
     * @return builder
     * @throws IllegalArgumentException if the threshold is not positive
     * @since 2.0
     */
    public ProxyDataSourceBuilder logSlowQuery(Duration threshold, System.Logger logger, System.Logger.Level level) {
        this.slowQueryLogging = SlowQueryLoggingListener.builder().threshold(threshold).logger(logger, level);
        return this;
    }

    /**
     * Log slow queries to a custom sink.
     *
     * @param threshold time after which a still-running query is reported; must be positive
     * @param sink      receives each formatted entry
     * @param enabled   checked before filtering and formatting
     * @return builder
     * @throws IllegalArgumentException if the threshold is not positive
     * @since 2.0
     */
    public ProxyDataSourceBuilder logSlowQuery(Duration threshold, Consumer<String> sink, BooleanSupplier enabled) {
        this.slowQueryLogging = SlowQueryLoggingListener.builder().threshold(threshold).sink(sink, enabled);
        return this;
    }

    /**
     * Log slow queries to {@code System.out}.
     *
     * @param threshold time after which a still-running query is reported; must be positive
     * @return builder
     * @throws IllegalArgumentException if the threshold is not positive
     * @since 2.0
     */
    public ProxyDataSourceBuilder logSlowQueryToSysOut(Duration threshold) {
        this.slowQueryLogging = SlowQueryLoggingListener.builder().threshold(threshold).systemOut();
        return this;
    }

    /**
     * Set the formatter used by both {@link #logQuery()} and {@link #logSlowQuery(Duration)} listeners, whichever
     * order they are configured in. For example {@code QueryLogFormatter.json()} or
     * {@code QueryLogFormatter.builder().without(Field.BATCH_SIZE).build()}.
     *
     * @param formatter formatter to use
     * @return builder
     * @since 2.0
     */
    public ProxyDataSourceBuilder queryLogFormatter(QueryLogFormatter formatter) {
        this.queryLogFormatter = Objects.requireNonNull(formatter, "formatter");
        return this;
    }

    /**
     * Enable query counting. Queries are counted into any open {@link net.ttddyy.dsproxy.QueryCounter} scope.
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
     */
    public ProxyDataSourceBuilder queryTypeDetector(QueryTypeDetector queryTypeDetector) {
        this.queryTypeDetector = queryTypeDetector;
        return this;
    }

    /**
     * Register given {@link ProxyDataSourceListener}. Explicitly registered listeners and lambda shortcuts run in call order;
     * built-in logging, counting and slow-query listeners run first, and tracing ({@code traceMethods}) runs last.
     *
     * @param listener a listener to register
     * @return builder
     */
    public ProxyDataSourceBuilder listener(ProxyDataSourceListener listener) {
        this.registeredListeners.add(listener);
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
        this.resultSetProxyLogicFactory = ResultSetProxyLogicFactory.DEFAULT;
        return this;
    }

    /**
     * Enables result set proxying with the specified proxy logic factory.
     *
     * @return builder
     * @since 1.4.3
     */
    public ProxyDataSourceBuilder proxyResultSet(ResultSetProxyLogicFactory factory) {
        this.resultSetProxyLogicFactory = factory;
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
        this.generatedKeysProxyLogicFactory = ResultSetProxyLogicFactory.DEFAULT;
        return this;
    }

    /**
     * Enable {@link java.sql.ResultSet} proxy for generated keys with given proxy logic factory.
     *
     * @return builder
     * @since 1.4.5
     */
    public ProxyDataSourceBuilder proxyGeneratedKeys(ResultSetProxyLogicFactory factory) {
        this.generatedKeysProxyLogicFactory = factory;
        return this;
    }

    /**
     * Enable {@link java.sql.ResultSet} proxy for generated keys that allows repeatable read.
     *
     * @return builder
     * @since 1.4.5
     */
    public ProxyDataSourceBuilder repeatableReadGeneratedKeys() {
        this.generatedKeysProxyLogicFactory = new RepeatableReadResultSetProxyLogicFactory();
        return this;
    }

    /**
     * Enables automatic retrieval of generated keys.
     *
     * <p>When enabled, the proxy always calls {@link Statement#getGeneratedKeys()} after query execution.
     * The retrieved {@link java.sql.ResultSet} is available via {@link QueryExecutionContext#getGeneratedKeys()}.
     *
     * <p>When this configuration is combined with {@link #proxyGeneratedKeys(ResultSetProxyLogicFactory)}, the proxied
     * {@link java.sql.ResultSet} will be returned from {@link QueryExecutionContext#getGeneratedKeys()}.
     *
     * <p>When the {@code autoClose} parameter is {@code true}, datasource-proxy closes the generated-keys
     * {@link java.sql.ResultSet} after invoking {@link ProxyDataSourceListener#afterQuery(QueryExecutionContext)}.
     * This behavior may not be ideal if an upper layer, such as an ORM or application code, needs to access the
     * generated keys because the result set is already closed when it tries to access them.
     *
     * <p>To support such a use case, specify {@link RepeatableReadResultSetProxyLogicFactory} and set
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
    public ProxyDataSourceBuilder autoRetrieveGeneratedKeys(boolean autoClose, ResultSetProxyLogicFactory factory) {
        this.autoRetrieveGeneratedKeys = true;
        this.autoCloseGeneratedKeys = autoClose;
        this.generatedKeysProxyLogicFactory = factory;
        return this;
    }

    /**
     * Enables automatic retrieval of generated keys using {@link RepeatableReadResultSetProxyLogicFactory}.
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
        this.generatedKeysProxyLogicFactory = new RepeatableReadResultSetProxyLogicFactory();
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
     * <p>Equivalent to {@code proxyResultSet(new RepeatableReadResultSetProxyLogicFactory())}.
     *
     * @return builder
     * @since 1.4.3
     */
    public ProxyDataSourceBuilder repeatableReadResultSet() {
        this.resultSetProxyLogicFactory = new RepeatableReadResultSetProxyLogicFactory();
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
     * @since 2.0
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
     * <p>The difference between {@link #build()} and this method is that the former returns a {@link ProxyDataSource}
     * instance, while the latter (this method) returns a pure proxy {@link DataSource} instance.
     * The {@link ProxyDataSource} instance is a concrete {@link DataSource} implementation that provides method
     * callbacks only for the {@code getConnection} methods.
     * On the other hand, the {@link DataSource} returned by this method is a pure proxy instance that triggers
     * method callbacks on all of its methods.
     *
     * @return a proxy {@link DataSource}
     * @see net.ttddyy.dsproxy.proxy.DataSourceProxyLogic
     * @see ProxyDataSource
     * @since 1.10
     */
    public DataSource buildProxy() {
        ProxyConfig proxyConfig = buildProxyConfig();
        return proxyConfig.getJdbcProxyFactory().createDataSource(this.dataSource, proxyConfig);
    }

    /**
     * Create a {@link ProxyDataSource}.
     *
     * <p>The returned {@link ProxyDataSource} is a concrete {@link DataSource} implementation that provides method
     * callbacks only for {@code getConnection} methods.
     * <p>Starting from v1.10, the newly added {@link #buildProxy()} method returns a pure {@link DataSource} proxy
     * that invokes method callbacks on all methods.
     *
     * @return a {@link ProxyDataSource}
     * @see #buildProxy()
     */
    public ProxyDataSource build() {
        ProxyConfig proxyConfig = buildProxyConfig();

        // build ProxyDataSource
        ProxyDataSource proxyDataSource = new ProxyDataSource();
        if (this.dataSource != null) {
            proxyDataSource.setDataSource(dataSource);
        }
        proxyDataSource.setProxyConfig(proxyConfig);
        return proxyDataSource;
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


        // countQuery listener
        if (this.countQuery) {
            listeners.add(new QueryCountListener(this.queryCounter, this.queryTypeDetector));
        }

        // tracing listener
        @Nullable ProxyDataSourceListener tracingListener = null;
        if (this.createTracingMethodListener) {
            tracingListener = buildTracingMethodListener();
        }


        // build proxy config
        ProxyConfig.Builder proxyConfigBuilder = ProxyConfig.Builder.create();

        for (ProxyDataSourceListener listener : listeners) {
            proxyConfigBuilder.listener(listener);
        }

        // explicitly registered listeners, in call order
        for (ProxyDataSourceListener listener : this.registeredListeners) {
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

        if (this.connectionIdManager != null) {
            proxyConfigBuilder.connectionIdManager(this.connectionIdManager);
        } else {
            proxyConfigBuilder.connectionIdManager(new DefaultConnectionIdManager());
        }

        // this can be null if creation of resultset proxy is disabled
        proxyConfigBuilder.resultSetProxyLogicFactory(this.resultSetProxyLogicFactory);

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
        proxyConfigBuilder.generatedKeysProxyLogicFactory(this.generatedKeysProxyLogicFactory);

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
