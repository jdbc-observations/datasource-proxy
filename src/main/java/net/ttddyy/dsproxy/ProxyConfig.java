package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.listener.CompositeProxyDataSourceListener;

import org.jspecify.annotations.Nullable;

import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.transform.ParameterTransformer;
import net.ttddyy.dsproxy.transform.QueryTransformer;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Hold configuration objects for creating a proxy.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.4.3
 */
public class ProxyConfig {

    private static class GeneratedKeysConfig {
        private @Nullable ResultSetProxyModeSelector proxyModeSelector; // null if generated keys proxy is disabled
        private boolean autoRetrieve;
        private boolean retrieveForBatchStatement = false;  // default false
        private boolean retrieveForBatchPreparedOrCallable = true;  // default true
        private boolean autoClose;
    }

    public static class Builder {
        private String dataSourceName = "";
        private final List<ProxyDataSourceListener> listeners = new ArrayList<>();
        private final List<JdbcInterceptor> interceptors = new ArrayList<>();
        private QueryTransformer queryTransformer = QueryTransformer.DEFAULT;
        private ParameterTransformer parameterTransformer = ParameterTransformer.DEFAULT;
        private JdbcProxyFactory jdbcProxyFactory = JdbcProxyFactory.DEFAULT;
        private @Nullable ResultSetProxyModeSelector resultSetProxyModeSelector;  // null if resultset proxy is disabled
        private ConnectionIdManager connectionIdManager = new DefaultConnectionIdManager();  // create instance every time
        private GeneratedKeysConfig generatedKeysConfig = new GeneratedKeysConfig();
        private boolean retrieveIsolationLevel;

        public static Builder create() {
            return new Builder();
        }

        public static Builder from(ProxyConfig proxyConfig) {
            Builder builder = new Builder();
            builder.listeners.addAll(proxyConfig.listener.getListeners());
            builder.interceptors.addAll(proxyConfig.interceptors);
            return builder
                    .dataSourceName(proxyConfig.dataSourceName)
                    .queryTransformer(proxyConfig.queryTransformer)
                    .parameterTransformer(proxyConfig.parameterTransformer)
                    .jdbcProxyFactory(proxyConfig.jdbcProxyFactory)
                    .resultSetProxyMode(proxyConfig.resultSetProxyModeSelector)
                    .connectionIdManager(proxyConfig.connectionIdManager)
                    .generatedKeysProxyMode(proxyConfig.generatedKeysConfig.proxyModeSelector)
                    .autoRetrieveGeneratedKeys(proxyConfig.generatedKeysConfig.autoRetrieve)
                    .retrieveGeneratedKeysForBatchStatement(proxyConfig.generatedKeysConfig.retrieveForBatchStatement)
                    .retrieveGeneratedKeysForBatchPreparedOrCallable(proxyConfig.generatedKeysConfig.retrieveForBatchPreparedOrCallable)
                    .autoCloseGeneratedKeys(proxyConfig.generatedKeysConfig.autoClose)
                    .retrieveIsolationLevel(proxyConfig.retrieveIsolationLevel)
                    ;
        }

        public ProxyConfig build() {
            ProxyConfig proxyConfig = new ProxyConfig();
            proxyConfig.dataSourceName = this.dataSourceName;
            proxyConfig.listener = new CompositeProxyDataSourceListener(this.listeners);
            proxyConfig.interceptors = List.copyOf(this.interceptors);
            proxyConfig.queryTransformer = this.queryTransformer;
            proxyConfig.parameterTransformer = this.parameterTransformer;
            proxyConfig.jdbcProxyFactory = this.jdbcProxyFactory;
            proxyConfig.resultSetProxyModeSelector = this.resultSetProxyModeSelector;
            proxyConfig.connectionIdManager = this.connectionIdManager;
            proxyConfig.retrieveIsolationLevel = this.retrieveIsolationLevel;

            // generated keys
            proxyConfig.generatedKeysConfig.proxyModeSelector = this.generatedKeysConfig.proxyModeSelector;
            proxyConfig.generatedKeysConfig.autoRetrieve = this.generatedKeysConfig.autoRetrieve;
            proxyConfig.generatedKeysConfig.autoClose = this.generatedKeysConfig.autoClose;
            proxyConfig.generatedKeysConfig.retrieveForBatchStatement = this.generatedKeysConfig.retrieveForBatchStatement;
            proxyConfig.generatedKeysConfig.retrieveForBatchPreparedOrCallable = this.generatedKeysConfig.retrieveForBatchPreparedOrCallable;

            return proxyConfig;
        }

        public Builder dataSourceName(String dataSourceName) {
            this.dataSourceName = dataSourceName;
            return this;
        }

        /**
         * Append a listener. Listeners nest: before callbacks run in registration order, after callbacks in reverse;
         * see {@link CompositeProxyDataSourceListener} for the order and exception rules.
         *
         * @param listener listener
         * @return builder
         * @since 2.0.0
         */
        public Builder listener(ProxyDataSourceListener listener) {
            this.listeners.add(listener);
            return this;
        }

        /**
         * Register a {@link JdbcInterceptor}. The first registered is the outermost.
         *
         * @param interceptor interceptor
         * @return builder
         * @since 2.0.0
         */
        public Builder interceptor(JdbcInterceptor interceptor) {
            this.interceptors.add(interceptor);
            return this;
        }

        public Builder queryTransformer(QueryTransformer queryTransformer) {
            this.queryTransformer = queryTransformer;
            return this;
        }

        public Builder parameterTransformer(ParameterTransformer parameterTransformer) {
            this.parameterTransformer = parameterTransformer;
            return this;
        }

        public Builder jdbcProxyFactory(JdbcProxyFactory jdbcProxyFactory) {
            this.jdbcProxyFactory = jdbcProxyFactory;
            return this;
        }

        /**
         * @param resultSetProxyMode kind of result set proxy: a {@link ResultSetProxyMode}, or a selector to choose it per
         *                           query; {@code null} disables result set proxying
         * @return builder
         * @since 2.0.0
         */
        public Builder resultSetProxyMode(@Nullable ResultSetProxyModeSelector resultSetProxyMode) {
            this.resultSetProxyModeSelector = resultSetProxyMode;
            return this;
        }

        public Builder autoRetrieveGeneratedKeys(boolean autoRetrieveGeneratedKeys) {
            this.generatedKeysConfig.autoRetrieve = autoRetrieveGeneratedKeys;
            return this;
        }

        public Builder autoCloseGeneratedKeys(boolean autoCloseGeneratedKeys) {
            this.generatedKeysConfig.autoClose = autoCloseGeneratedKeys;
            return this;
        }

        public Builder retrieveGeneratedKeysForBatchStatement(boolean retrieveForBatchStatement) {
            this.generatedKeysConfig.retrieveForBatchStatement = retrieveForBatchStatement;
            return this;
        }

        public Builder retrieveGeneratedKeysForBatchPreparedOrCallable(boolean retrieveForBatchPreparedOrCallable) {
            this.generatedKeysConfig.retrieveForBatchPreparedOrCallable = retrieveForBatchPreparedOrCallable;
            return this;
        }

        /**
         * @param generatedKeysProxyMode kind of generated-keys proxy: a {@link ResultSetProxyMode}, or a selector to choose
         *                               it per query; {@code null} disables generated-keys proxying
         * @return builder
         * @since 2.0.0
         */
        public Builder generatedKeysProxyMode(@Nullable ResultSetProxyModeSelector generatedKeysProxyMode) {
            this.generatedKeysConfig.proxyModeSelector = generatedKeysProxyMode;
            return this;
        }

        public Builder connectionIdManager(ConnectionIdManager connectionIdManager) {
            this.connectionIdManager = connectionIdManager;
            return this;
        }

        /**
         * When set to {@code true}, retrieve the isolation level from the connection.
         *
         * @param retrieveIsolationLevel whether to retrieve the isolation level
         * @return builder
         * @since 1.10
         */
        public Builder retrieveIsolationLevel(boolean retrieveIsolationLevel) {
            this.retrieveIsolationLevel = retrieveIsolationLevel;
            return this;
        }

    }

    private String dataSourceName;
    private CompositeProxyDataSourceListener listener;
    private List<JdbcInterceptor> interceptors = List.of();
    private QueryTransformer queryTransformer;
    private ParameterTransformer parameterTransformer;
    private JdbcProxyFactory jdbcProxyFactory;
    private @Nullable ResultSetProxyModeSelector resultSetProxyModeSelector;
    private ConnectionIdManager connectionIdManager;
    private GeneratedKeysConfig generatedKeysConfig = new GeneratedKeysConfig();
    private boolean retrieveIsolationLevel;

    @SuppressWarnings("NullAway.Init")  // fields are set by Builder.build()
    public ProxyConfig() {
    }

    public String getDataSourceName() {
        return dataSourceName;
    }

    /**
     * @return composite of the registered listeners
     * @since 2.0.0
     */
    public ProxyDataSourceListener getListener() {
        return this.listener;
    }

    /**
     * @return registered interceptors in registration order (first = outermost); unmodifiable, never {@code null}
     * @since 2.0.0
     */
    public List<JdbcInterceptor> getInterceptors() {
        return this.interceptors;
    }

    public QueryTransformer getQueryTransformer() {
        return queryTransformer;
    }

    public ParameterTransformer getParameterTransformer() {
        return parameterTransformer;
    }

    public JdbcProxyFactory getJdbcProxyFactory() {
        return jdbcProxyFactory;
    }

    /**
     * @return selector of the result set proxy kind, or {@code null} when result set proxying is disabled
     * @since 2.0.0
     */
    public @Nullable ResultSetProxyModeSelector getResultSetProxyModeSelector() {
        return this.resultSetProxyModeSelector;
    }

    /**
     * @return {@code true} when a {@link ResultSetProxyModeSelector} for {@link ResultSet} is specified
     * @since 1.4.5
     */
    public boolean isResultSetProxyEnabled() {
        return this.resultSetProxyModeSelector != null;
    }


    /**
     * @return selector of the generated-keys proxy kind, or {@code null} when generated-keys proxying is disabled
     * @since 2.0.0
     */
    public @Nullable ResultSetProxyModeSelector getGeneratedKeysProxyModeSelector() {
        return this.generatedKeysConfig.proxyModeSelector;
    }

    /**
     * When this returns {@code true}, the proxy handler always calls {@link Statement#getGeneratedKeys()} and stores the result in
     * {@link net.ttddyy.dsproxy.listener.QueryExecutionContext}.
     * Also, if {@link Statement#getGeneratedKeys()} is called while the cached generated-keys {@link ResultSet} is
     * still open, the cached result set is returned. If it is closed, calling {@link Statement#getGeneratedKeys()}
     * returns a new {@link ResultSet}. (Calling {@link Statement#getGeneratedKeys()} multiple times is not defined
     * in the JDBC specification, so behavior depends on the JDBC driver.)
     *
     * If {@code false} is returned, {@link net.ttddyy.dsproxy.listener.QueryExecutionContext#getGeneratedKeys()} returns {@code null}.
     *
     * @return {@code true} if generated-keys retrieval is enabled
     * @since 1.4.5
     */
    public boolean isAutoRetrieveGeneratedKeys() {
        return this.generatedKeysConfig.autoRetrieve;
    }

    /**
     * Returns {@code true} when a proxy mode for generated keys is specified.
     *
     * @return {@code true} when a {@link ResultSetProxyModeSelector} for generated keys is specified
     * @see ProxyConfig.Builder#generatedKeysProxyMode(ResultSetProxyModeSelector)
     * @since 1.4.5
     */
    public boolean isGeneratedKeysProxyEnabled() {
        return this.generatedKeysConfig.proxyModeSelector != null;
    }

    /**
     * Whether to automatically close the {@link ResultSet} for retrieved generated keys.
     *
     * When this returns {@code true}, the automatically retrieved generated-keys {@link ResultSet} is closed after
     * {@link ProxyDataSourceListener#afterQuery} finishes. The result of an explicit call to
     * {@link Statement#getGeneratedKeys()} is not closed by this setting.
     *
     * @since 1.4.5
     */
    public boolean isAutoCloseGeneratedKeys() {
        return this.generatedKeysConfig.autoClose;
    }

    /**
     * Whether to automatically retrieve generated keys for batch statements.
     *
     * The default is {@code false}.
     *
     * @since 1.4.6
     */
    public boolean isRetrieveGeneratedKeysForBatchStatement() {
        return this.generatedKeysConfig.retrieveForBatchStatement;
    }

    /**
     * Whether to automatically retrieve generated keys for batch prepared or callable statements.
     *
     * The default is {@code true}.
     *
     * @since 1.4.6
     */
    public boolean isRetrieveGeneratedKeysForBatchPreparedOrCallable() {
        return this.generatedKeysConfig.retrieveForBatchPreparedOrCallable;
    }

    public ConnectionIdManager getConnectionIdManager() {
        return connectionIdManager;
    }

    /**
     * Whether to retrieve the isolation level from the connection.
     *
     * @return {@code true} to retrieve the isolation level from the connection
     * @since 1.10
     */
    public boolean isRetrieveIsolationLevel() {
        return this.retrieveIsolationLevel;
    }

    /**
     * Set whether to retrieve the isolation level from the connection.
     *
     * @param retrieveIsolationLevel {@code true} to retrieve
     * @since 1.10
     */
    public void setRetrieveIsolationLevel(boolean retrieveIsolationLevel) {
        this.retrieveIsolationLevel = retrieveIsolationLevel;
    }
}
