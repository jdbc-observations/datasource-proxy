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
import net.ttddyy.dsproxy.listener.TracingMethodListener;
import net.ttddyy.dsproxy.listener.logging.CommonsLogLevel;
import net.ttddyy.dsproxy.listener.logging.CommonsQueryLoggingListener;
import net.ttddyy.dsproxy.listener.logging.CommonsSlowQueryListener;
import net.ttddyy.dsproxy.listener.logging.DefaultJsonQueryLogEntryCreator;
import net.ttddyy.dsproxy.listener.logging.DefaultQueryLogEntryCreator;
import net.ttddyy.dsproxy.listener.logging.JULQueryLoggingListener;
import net.ttddyy.dsproxy.listener.logging.JULSlowQueryListener;
import net.ttddyy.dsproxy.listener.logging.Log4jLogLevel;
import net.ttddyy.dsproxy.listener.logging.Log4jQueryLoggingListener;
import net.ttddyy.dsproxy.listener.logging.Log4jSlowQueryListener;
import net.ttddyy.dsproxy.listener.logging.LoggingFilter;
import net.ttddyy.dsproxy.listener.logging.QueryLogEntryCreator;
import net.ttddyy.dsproxy.listener.logging.SLF4JLogLevel;
import net.ttddyy.dsproxy.listener.logging.SLF4JQueryLoggingListener;
import net.ttddyy.dsproxy.listener.logging.SLF4JSlowQueryListener;
import net.ttddyy.dsproxy.listener.logging.SystemOutQueryLoggingListener;
import net.ttddyy.dsproxy.listener.logging.SystemOutSlowQueryListener;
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
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Builder for {@link net.ttddyy.dsproxy.support.ProxyDataSource}.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.3
 */
public class ProxyDataSourceBuilder {

    /**
     * Functional interface to be called for formatting a query.
     *
     * @since 1.9
     */
    // TODO: add @FunctionalInterface once codebase is java8
    public interface FormatQueryCallback {
        String format(String query);
    }

    private @Nullable DataSource dataSource;
    private @Nullable String dataSourceName;

    // For building TracingMethodListener
    private boolean createTracingMethodListener;
    private TracingMethodListener.@Nullable TracingCondition tracingCondition;
    private TracingMethodListener.@Nullable TracingMessageConsumer tracingMessageConsumer;

    // For building QueryLoggingListeners
    private @Nullable LoggingFilter loggingFilter;

    // CommonsQueryLoggingListener
    private boolean createCommonsQueryListener;
    private @Nullable CommonsLogLevel commonsLogLevel;
    private @Nullable String commonsLoggerName;

    // for SLF4JQueryLoggingListener
    private boolean createSlf4jQueryListener;
    private @Nullable SLF4JLogLevel slf4jLogLevel;
    private @Nullable String slf4jLoggerName;

    // for JULQueryLoggingListener
    private boolean createJulQueryListener;
    private @Nullable Level julLogLevel;
    private @Nullable String julLoggerName;

    // for Log4jQueryLoggingListener
    private boolean createLog4jQueryListener;
    private @Nullable Log4jLogLevel log4jLogLevel;
    private @Nullable String log4jLoggerName;

    // for SystemOutQueryLoggingListener
    private boolean createSysOutQueryListener;


    // For building  SlowQueryListeners

    private long slowQueryThreshold;
    private TimeUnit slowQueryTimeUnit;

    // for CommonsSlowQueryListener
    private boolean createCommonsSlowQueryListener;
    private @Nullable CommonsLogLevel commonsSlowQueryLogLevel;
    private @Nullable String commonsSlowQueryLogName;

    // for SLF4JSlowQueryListener
    private boolean createSlf4jSlowQueryListener;
    private @Nullable SLF4JLogLevel slf4jSlowQueryLogLevel;
    private @Nullable String slf4jSlowQueryLoggerName;

    // for JULSlowQueryListener
    private boolean createJulSlowQueryListener;
    private @Nullable Level julSlowQueryLogLevel;
    private @Nullable String julSlowQueryLoggerName;

    // for Log4jSlowQueryListener
    private boolean createLog4jSlowQueryListener;
    private @Nullable Log4jLogLevel log4jSlowQueryLogLevel;
    private @Nullable String log4jSlowQueryLoggerName;

    // for SystemOutSlowQueryListener
    private boolean createSysOutSlowQueryListener;

    private boolean countQuery;
    private @Nullable DataSourceQueryCounter queryCounter;
    private QueryTypeDetector queryTypeDetector = QueryUtils::getQueryType;

    private boolean jsonFormat;
    private boolean multiline;
    private @Nullable FormatQueryCallback formatQueryCallback;
    private boolean writeIsolation;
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
     * Register {@link CommonsQueryLoggingListener}.
     *
     * @return builder
     */
    public ProxyDataSourceBuilder logQueryByCommons() {
        return logQueryByCommons(null, null);
    }

    /**
     * Register {@link CommonsQueryLoggingListener}.
     *
     * @param logLevel log level for commons
     * @return builder
     */
    public ProxyDataSourceBuilder logQueryByCommons(CommonsLogLevel logLevel) {
        return logQueryByCommons(logLevel, null);
    }

    /**
     * Register {@link CommonsQueryLoggingListener}.
     *
     * @param commonsLoggerName commons logger name
     * @return builder
     * @since 1.3.1
     */
    public ProxyDataSourceBuilder logQueryByCommons(String commonsLoggerName) {
        return logQueryByCommons(null, commonsLoggerName);
    }

    /**
     * Register {@link CommonsQueryLoggingListener}.
     *
     * @param logLevel          log level for commons
     * @param commonsLoggerName commons logger name
     * @return builder
     * @since 1.3.1
     */
    public ProxyDataSourceBuilder logQueryByCommons(CommonsLogLevel logLevel, String commonsLoggerName) {
        this.createCommonsQueryListener = true;
        this.commonsLogLevel = logLevel;
        this.commonsLoggerName = commonsLoggerName;
        return this;
    }

    /**
     * Register {@link CommonsSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @return builder
     * @since 1.4.1
     */
    public ProxyDataSourceBuilder logSlowQueryByCommons(long thresholdTime, TimeUnit timeUnit) {
        return logSlowQueryByCommons(thresholdTime, timeUnit, null, null);
    }

    /**
     * Register {@link CommonsSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @param logLevel      log level for commons
     * @return builder
     * @since 1.4.1
     */
    public ProxyDataSourceBuilder logSlowQueryByCommons(long thresholdTime, TimeUnit timeUnit, CommonsLogLevel logLevel) {
        return logSlowQueryByCommons(thresholdTime, timeUnit, logLevel, null);
    }

    /**
     * Register {@link CommonsSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @param logName       commons logger name
     * @return builder
     * @since 1.4.1
     */
    public ProxyDataSourceBuilder logSlowQueryByCommons(long thresholdTime, TimeUnit timeUnit, String logName) {
        return logSlowQueryByCommons(thresholdTime, timeUnit, null, logName);
    }

    /**
     * Register {@link CommonsSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @param logLevel      log level for commons
     * @param logName       commons logger name
     * @return builder
     * @since 1.4.1
     */
    public ProxyDataSourceBuilder logSlowQueryByCommons(long thresholdTime, TimeUnit timeUnit, CommonsLogLevel logLevel, String logName) {
        this.createCommonsSlowQueryListener = true;
        this.slowQueryThreshold = thresholdTime;
        this.slowQueryTimeUnit = timeUnit;
        this.commonsSlowQueryLogLevel = logLevel;
        this.commonsSlowQueryLogName = logName;
        return this;
    }

    /**
     * Register {@link SLF4JQueryLoggingListener}.
     *
     * @return builder
     */
    public ProxyDataSourceBuilder logQueryBySlf4j() {
        return logQueryBySlf4j(null, null);
    }

    /**
     * Register {@link SLF4JQueryLoggingListener}.
     *
     * @param logLevel log level for slf4j
     * @return builder
     */
    public ProxyDataSourceBuilder logQueryBySlf4j(SLF4JLogLevel logLevel) {
        return logQueryBySlf4j(logLevel, null);
    }

    /**
     * Register {@link SLF4JQueryLoggingListener}.
     *
     * @param slf4jLoggerName slf4j logger name
     * @return builder
     * @since 1.3.1
     */
    public ProxyDataSourceBuilder logQueryBySlf4j(String slf4jLoggerName) {
        return logQueryBySlf4j(null, slf4jLoggerName);
    }

    /**
     * Register {@link SLF4JQueryLoggingListener}.
     *
     * @param logLevel        log level for slf4j
     * @param slf4jLoggerName slf4j logger name
     * @return builder
     * @since 1.3.1
     */
    public ProxyDataSourceBuilder logQueryBySlf4j(SLF4JLogLevel logLevel, String slf4jLoggerName) {
        this.createSlf4jQueryListener = true;
        this.slf4jLogLevel = logLevel;
        this.slf4jLoggerName = slf4jLoggerName;
        return this;
    }

    /**
     * Register {@link SLF4JSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @return builder
     * @since 1.4.1
     */
    public ProxyDataSourceBuilder logSlowQueryBySlf4j(long thresholdTime, TimeUnit timeUnit) {
        return logSlowQueryBySlf4j(thresholdTime, timeUnit, null, null);
    }

    /**
     * Register {@link SLF4JSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @param logLevel      log level for slf4j
     * @return builder
     * @since 1.4.1
     */
    public ProxyDataSourceBuilder logSlowQueryBySlf4j(long thresholdTime, TimeUnit timeUnit, SLF4JLogLevel logLevel) {
        return logSlowQueryBySlf4j(thresholdTime, timeUnit, logLevel, null);
    }

    /**
     * Register {@link SLF4JSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @param loggerName    slf4j logger name
     * @return builder
     * @since 1.4.1
     */
    public ProxyDataSourceBuilder logSlowQueryBySlf4j(long thresholdTime, TimeUnit timeUnit, String loggerName) {
        return logSlowQueryBySlf4j(thresholdTime, timeUnit, null, loggerName);
    }

    /**
     * Register {@link SLF4JSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @param logLevel      log level for slf4j
     * @param loggerName    slf4j logger name
     * @return builder
     * @since 1.4.1
     */
    public ProxyDataSourceBuilder logSlowQueryBySlf4j(long thresholdTime, TimeUnit timeUnit, SLF4JLogLevel logLevel, String loggerName) {
        this.createSlf4jSlowQueryListener = true;
        this.slowQueryThreshold = thresholdTime;
        this.slowQueryTimeUnit = timeUnit;
        this.slf4jSlowQueryLogLevel = logLevel;
        this.slf4jSlowQueryLoggerName = loggerName;
        return this;
    }

    /**
     * Register {@link JULQueryLoggingListener}.
     *
     * @return builder
     * @since 1.4
     */
    public ProxyDataSourceBuilder logQueryByJUL() {
        return logQueryByJUL(null, null);
    }

    /**
     * Register {@link JULQueryLoggingListener}.
     *
     * @param logLevel log level for JUL
     * @return builder
     * @since 1.4
     */
    public ProxyDataSourceBuilder logQueryByJUL(Level logLevel) {
        return logQueryByJUL(logLevel, null);
    }

    /**
     * Register {@link JULQueryLoggingListener}.
     *
     * @param julLoggerName JUL logger name
     * @return builder
     * @since 1.4
     */
    public ProxyDataSourceBuilder logQueryByJUL(String julLoggerName) {
        return logQueryByJUL(null, julLoggerName);
    }

    /**
     * Register {@link JULQueryLoggingListener}.
     *
     * @param logLevel      log level for JUL
     * @param julLoggerName JUL logger name
     * @return builder
     * @since 1.4
     */
    public ProxyDataSourceBuilder logQueryByJUL(Level logLevel, String julLoggerName) {
        this.createJulQueryListener = true;
        this.julLogLevel = logLevel;
        this.julLoggerName = julLoggerName;
        return this;
    }

    /**
     * Register {@link JULSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @return builder
     * @since 1.4.1
     */
    public ProxyDataSourceBuilder logSlowQueryByJUL(long thresholdTime, TimeUnit timeUnit) {
        return logSlowQueryByJUL(thresholdTime, timeUnit, null, null);
    }

    /**
     * Register {@link JULSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @param logLevel      log level for JUL
     * @return builder
     * @since 1.4.1
     */
    public ProxyDataSourceBuilder logSlowQueryByJUL(long thresholdTime, TimeUnit timeUnit, Level logLevel) {
        return logSlowQueryByJUL(thresholdTime, timeUnit, logLevel, null);
    }

    /**
     * Register {@link JULSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @param loggerName    JUL logger name
     * @return builder
     * @since 1.4.1
     */
    public ProxyDataSourceBuilder logSlowQueryByJUL(long thresholdTime, TimeUnit timeUnit, String loggerName) {
        return logSlowQueryByJUL(thresholdTime, timeUnit, null, loggerName);
    }

    /**
     * Register {@link JULSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @param logLevel      log level for JUL
     * @param loggerName    JUL logger name
     * @return builder
     * @since 1.4.1
     */
    public ProxyDataSourceBuilder logSlowQueryByJUL(long thresholdTime, TimeUnit timeUnit, Level logLevel, String loggerName) {
        this.createJulSlowQueryListener = true;
        this.slowQueryThreshold = thresholdTime;
        this.slowQueryTimeUnit = timeUnit;
        this.julSlowQueryLogLevel = logLevel;
        this.julSlowQueryLoggerName = loggerName;
        return this;
    }


    /**
     * Register {@link Log4jQueryLoggingListener}.
     *
     * @return builder
     * @since 1.8
     */
    public ProxyDataSourceBuilder logQueryByLog4j() {
        return logQueryByLog4j(null, null);
    }

    /**
     * Register {@link Log4jQueryLoggingListener}.
     *
     * @param log4jLogLevel log level for log4j
     * @return builder
     * @since 1.8
     */
    public ProxyDataSourceBuilder logQueryByLog4j(Log4jLogLevel log4jLogLevel) {
        return logQueryByLog4j(log4jLogLevel, null);
    }

    /**
     * Register {@link Log4jQueryLoggingListener}.
     *
     * @param loggerName log4j logger name
     * @return builder
     * @since 1.8
     */
    public ProxyDataSourceBuilder logQueryByLog4j(String loggerName) {
        return logQueryByLog4j(null, loggerName);
    }

    /**
     * Register {@link Log4jQueryLoggingListener}.
     *
     * @param logLevel   log level for log4j
     * @param loggerName log4j logger name
     * @return builder
     * @since 1.8
     */
    public ProxyDataSourceBuilder logQueryByLog4j(Log4jLogLevel logLevel, String loggerName) {
        this.createLog4jQueryListener = true;
        this.log4jLogLevel = logLevel;
        this.log4jLoggerName = loggerName;
        return this;
    }

    /**
     * Register {@link Log4jSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @return builder
     * @since 1.8
     */
    public ProxyDataSourceBuilder logSlowQueryByLog4j(long thresholdTime, TimeUnit timeUnit) {
        return logSlowQueryByLog4j(thresholdTime, timeUnit, null, null);
    }

    /**
     * Register {@link Log4jSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @param logLevel      log level for log4j
     * @return builder
     * @since 1.8
     */
    public ProxyDataSourceBuilder logSlowQueryByLog4j(long thresholdTime, TimeUnit timeUnit, Log4jLogLevel logLevel) {
        return logSlowQueryByLog4j(thresholdTime, timeUnit, logLevel, null);
    }

    /**
     * Register {@link Log4jSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @param loggerName    Log4j logger name
     * @return builder
     * @since 1.8
     */
    public ProxyDataSourceBuilder logSlowQueryByLog4j(long thresholdTime, TimeUnit timeUnit, String loggerName) {
        return logSlowQueryByLog4j(thresholdTime, timeUnit, null, loggerName);
    }

    /**
     * Register {@link Log4jSlowQueryListener}.
     *
     * @param thresholdTime slow query threshold time
     * @param timeUnit      slow query threshold time unit
     * @param logLevel      log level for JUL
     * @param loggerName    Log4j logger name
     * @return builder
     * @since 1.8
     */
    public ProxyDataSourceBuilder logSlowQueryByLog4j(long thresholdTime, TimeUnit timeUnit, Log4jLogLevel logLevel, String loggerName) {
        this.createLog4jSlowQueryListener = true;
        this.slowQueryThreshold = thresholdTime;
        this.slowQueryTimeUnit = timeUnit;
        this.log4jSlowQueryLogLevel = logLevel;
        this.log4jSlowQueryLoggerName = loggerName;
        return this;
    }

    /**
     * Register {@link SystemOutQueryLoggingListener}.
     *
     * @return builder
     */
    public ProxyDataSourceBuilder logQueryToSysOut() {
        this.createSysOutQueryListener = true;
        return this;

    }

    /**
     * Register {@link SystemOutSlowQueryListener}.
     *
     * @return builder
     * @since 1.4.1
     */
    public ProxyDataSourceBuilder logSlowQueryToSysOut(long thresholdTime, TimeUnit timeUnit) {
        this.createSysOutSlowQueryListener = true;
        this.slowQueryThreshold = thresholdTime;
        this.slowQueryTimeUnit = timeUnit;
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
     * Format logging output as JSON.
     * <p>
     * This method is mutually exclusive to {@link #formatQuery(FormatQueryCallback)}.
     *
     * @return builder
     */
    public ProxyDataSourceBuilder asJson() {
        this.jsonFormat = true;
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
     * Use multiline output for logging query.
     *
     * @return builder
     * @since 1.4.1
     */
    public ProxyDataSourceBuilder multiline() {
        this.multiline = true;
        return this;
    }

    /**
     * Register a {@link LoggingFilter}.
     *
     * @param loggingFilter a logging filter to register
     * @return builder
     * @since 1.11
     */
    public ProxyDataSourceBuilder loggingFilter(LoggingFilter loggingFilter) {
        this.loggingFilter = loggingFilter;
        return this;
    }

    /**
     * Take a callback that could format a query for logging.
     * <p>
     * This method is mutually exclusive to {@link #asJson()}.
     *
     * @param formatQueryCallback A callback to format the query
     * @return builder
     * @since 1.9
     */
    public ProxyDataSourceBuilder formatQuery(FormatQueryCallback formatQueryCallback) {
        this.formatQueryCallback = formatQueryCallback;
        return this;
    }

    /**
     * Add connection isolation to logging query.
     * <p>Since version 1.10, this option is only meaningful when {@link #retrieveIsolation()} is called.
     *
     * @return builder
     * @since 1.8
     */
    public ProxyDataSourceBuilder writeIsolation() {
        this.writeIsolation = true;
        return this;
    }

    /**
     * Retrieve the isolation level from the connection.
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
        if (this.createCommonsQueryListener) {
            listeners.add(buildCommonsQueryListener());
        }
        if (this.createSlf4jQueryListener) {
            listeners.add(buildSlf4jQueryListener());
        }
        if (this.createJulQueryListener) {
            listeners.add(buildJulQueryListener());
        }
        if (this.createSysOutQueryListener) {
            listeners.add(buildSysOutQueryListener());
        }
        if (this.createLog4jQueryListener) {
            listeners.add(buildLog4jQueryListener());
        }

        // slow query logging listeners
        if (this.createCommonsSlowQueryListener) {
            listeners.add(buildCommonsSlowQueryListener());
        }
        if (this.createSlf4jSlowQueryListener) {
            listeners.add(buildSlf4jSlowQueryListener());
        }
        if (this.createJulSlowQueryListener) {
            listeners.add(buildJulSlowQueryListener());
        }
        if (this.createSysOutSlowQueryListener) {
            listeners.add(buildSysOutSlowQueryListener());
        }
        if (this.createLog4jSlowQueryListener) {
            listeners.add(buildLog4jSlowQueryListener());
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

    private CommonsQueryLoggingListener buildCommonsQueryListener() {
        CommonsQueryLoggingListener listener = new CommonsQueryLoggingListener();
        if (this.commonsLogLevel != null) {
            listener.setLogLevel(this.commonsLogLevel);
        }
        if (this.commonsLoggerName != null && !this.commonsLoggerName.isEmpty()) {
            listener.setLog(this.commonsLoggerName);
        }
        listener.setQueryLogEntryCreator(buildQueryLogEntryCreator());
        if (this.retrieveIsolation && this.writeIsolation) {
            listener.setWriteIsolation(true);
        }
        if (this.loggingFilter != null) {
            listener.setLoggingFilter(this.loggingFilter);
        }
        return listener;
    }

    private CommonsSlowQueryListener buildCommonsSlowQueryListener() {
        CommonsSlowQueryListener listener = new CommonsSlowQueryListener(this.slowQueryThreshold, this.slowQueryTimeUnit);
        if (this.commonsSlowQueryLogLevel != null) {
            listener.setLogLevel(this.commonsSlowQueryLogLevel);
        }
        if (this.commonsSlowQueryLogName != null) {
            listener.setLog(this.commonsSlowQueryLogName);
        }
        listener.setQueryLogEntryCreator(buildQueryLogEntryCreator());
        if (this.retrieveIsolation && this.writeIsolation) {
            listener.setWriteIsolation(true);
        }
        return listener;
    }

    private SLF4JQueryLoggingListener buildSlf4jQueryListener() {
        SLF4JQueryLoggingListener listener = new SLF4JQueryLoggingListener();
        if (this.slf4jLogLevel != null) {
            listener.setLogLevel(this.slf4jLogLevel);
        }
        if (this.slf4jLoggerName != null && !this.slf4jLoggerName.isEmpty()) {
            listener.setLogger(this.slf4jLoggerName);
        }
        listener.setQueryLogEntryCreator(buildQueryLogEntryCreator());
        if (this.retrieveIsolation && this.writeIsolation) {
            listener.setWriteIsolation(true);
        }
        if (this.loggingFilter != null) {
            listener.setLoggingFilter(this.loggingFilter);
        }
        return listener;
    }

    private SLF4JSlowQueryListener buildSlf4jSlowQueryListener() {
        SLF4JSlowQueryListener listener = new SLF4JSlowQueryListener(this.slowQueryThreshold, this.slowQueryTimeUnit);
        if (this.slf4jSlowQueryLogLevel != null) {
            listener.setLogLevel(this.slf4jSlowQueryLogLevel);
        }
        if (this.slf4jSlowQueryLoggerName != null) {
            listener.setLogger(this.slf4jSlowQueryLoggerName);
        }
        listener.setQueryLogEntryCreator(buildQueryLogEntryCreator());
        if (this.retrieveIsolation && this.writeIsolation) {
            listener.setWriteIsolation(true);
        }
        return listener;
    }

    private Log4jQueryLoggingListener buildLog4jQueryListener() {
        Log4jQueryLoggingListener listener = new Log4jQueryLoggingListener();
        if (this.log4jLogLevel != null) {
            listener.setLogLevel(this.log4jLogLevel);
        }
        if (this.log4jLoggerName != null && !this.log4jLoggerName.isEmpty()) {
            listener.setLogger(this.log4jLoggerName);
        }
        listener.setQueryLogEntryCreator(buildQueryLogEntryCreator());
        if (this.retrieveIsolation && this.writeIsolation) {
            listener.setWriteIsolation(true);
        }
        if (this.loggingFilter != null) {
            listener.setLoggingFilter(this.loggingFilter);
        }
        return listener;
    }

    private Log4jSlowQueryListener buildLog4jSlowQueryListener() {
        Log4jSlowQueryListener listener = new Log4jSlowQueryListener(this.slowQueryThreshold, this.slowQueryTimeUnit);
        if (this.log4jSlowQueryLogLevel != null) {
            listener.setLogLevel(this.log4jSlowQueryLogLevel);
        }
        if (this.log4jSlowQueryLoggerName != null) {
            listener.setLogger(this.log4jSlowQueryLoggerName);
        }
        listener.setQueryLogEntryCreator(buildQueryLogEntryCreator());
        if (this.retrieveIsolation && this.writeIsolation) {
            listener.setWriteIsolation(true);
        }
        return listener;
    }

    private JULQueryLoggingListener buildJulQueryListener() {
        JULQueryLoggingListener listener = new JULQueryLoggingListener();
        if (this.julLogLevel != null) {
            listener.setLogLevel(this.julLogLevel);
        }
        if (this.julLoggerName != null && !this.julLoggerName.isEmpty()) {
            listener.setLogger(this.julLoggerName);
        }
        listener.setQueryLogEntryCreator(buildQueryLogEntryCreator());
        if (this.retrieveIsolation && this.writeIsolation) {
            listener.setWriteIsolation(true);
        }
        if (this.loggingFilter != null) {
            listener.setLoggingFilter(this.loggingFilter);
        }
        return listener;
    }

    private JULSlowQueryListener buildJulSlowQueryListener() {
        JULSlowQueryListener listener = new JULSlowQueryListener(this.slowQueryThreshold, this.slowQueryTimeUnit);
        if (this.julSlowQueryLogLevel != null) {
            listener.setLogLevel(this.julSlowQueryLogLevel);
        }
        if (this.julSlowQueryLoggerName != null) {
            listener.setLogger(this.julSlowQueryLoggerName);
        }
        listener.setQueryLogEntryCreator(buildQueryLogEntryCreator());
        if (this.retrieveIsolation && this.writeIsolation) {
            listener.setWriteIsolation(true);
        }
        return listener;
    }

    private SystemOutQueryLoggingListener buildSysOutQueryListener() {
        SystemOutQueryLoggingListener listener = new SystemOutQueryLoggingListener();
        listener.setQueryLogEntryCreator(buildQueryLogEntryCreator());
        if (this.retrieveIsolation && this.writeIsolation) {
            listener.setWriteIsolation(true);
        }
        if (this.loggingFilter != null) {
            listener.setLoggingFilter(this.loggingFilter);
        }
        return listener;
    }

    private SystemOutSlowQueryListener buildSysOutSlowQueryListener() {
        SystemOutSlowQueryListener listener = new SystemOutSlowQueryListener(this.slowQueryThreshold, this.slowQueryTimeUnit);
        listener.setQueryLogEntryCreator(buildQueryLogEntryCreator());
        if (this.retrieveIsolation && this.writeIsolation) {
            listener.setWriteIsolation(true);
        }
        return listener;
    }

    private QueryLogEntryCreator buildQueryLogEntryCreator() {
        boolean createLogEntryCreator = this.jsonFormat || this.multiline || this.formatQueryCallback != null;
        if (!createLogEntryCreator) {
            return new DefaultQueryLogEntryCreator();  // default
        }

        if (this.jsonFormat) {
            return new DefaultJsonQueryLogEntryCreator();
        }


        DefaultQueryLogEntryCreator creator;
        if (this.formatQueryCallback != null) {
            final FormatQueryCallback queryFormatter = this.formatQueryCallback;
            creator = new DefaultQueryLogEntryCreator() {
                @Override
                protected String formatQuery(String query) {
                    return queryFormatter.format(query);
                }

            };
        } else {
            creator = new DefaultQueryLogEntryCreator();
        }

        if (this.multiline) {
            creator.setMultiline(true);
        }
        return creator;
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
