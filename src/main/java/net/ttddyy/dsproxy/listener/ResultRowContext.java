package net.ttddyy.dsproxy.listener;

import org.jspecify.annotations.Nullable;

import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.proxy.ProxyConfig;

import java.sql.ResultSet;
import java.util.List;

/**
 * Context passed to {@link ProxyDataSourceListener#eachResultRow(ResultRowContext)}.
 * <p>{@link #getProxyResultSet()} is the proxy. Key any per-{@code ResultSet} state by identity
 * (for example, an {@code IdentityHashMap}) and remove it when the result set is closed.
 *
 * @author Tadaya Tsuyukubo
 * @see ProxyDataSourceListener#eachResultRow(ResultRowContext)
 * @since 2.0.0
 */
public final class ResultRowContext {

    private final ResultSet proxyResultSet;
    private final int rowNumber;
    private final List<QueryInfo> queries;
    private final boolean generatedKeys;
    private final @Nullable String dataSourceName;
    private final @Nullable String connectionId;
    private final ProxyConfig proxyConfig;

    public ResultRowContext(ResultSet proxyResultSet, int rowNumber, List<QueryInfo> queries, boolean generatedKeys,
                            @Nullable String dataSourceName, @Nullable String connectionId, ProxyConfig proxyConfig) {
        this.proxyResultSet = proxyResultSet;
        this.rowNumber = rowNumber;
        this.queries = queries;
        this.generatedKeys = generatedKeys;
        this.dataSourceName = dataSourceName;
        this.connectionId = connectionId;
        this.proxyConfig = proxyConfig;
    }

    /**
     * The proxied {@link ResultSet} the application is reading.
     */
    public ResultSet getProxyResultSet() {
        return this.proxyResultSet;
    }

    /**
     * One-based number of the row just read.
     */
    public int getRowNumber() {
        return this.rowNumber;
    }

    /**
     * Queries that produced the result set.
     */
    public List<QueryInfo> getQueries() {
        return this.queries;
    }

    /**
     * Whether the result set is a generated-keys result set.
     */
    public boolean isGeneratedKeys() {
        return this.generatedKeys;
    }

    /**
     * Name of the proxied data source, copied from the connection when the row was read.
     *
     * @return data source name; may be {@code null}
     */
    public @Nullable String getDataSourceName() {
        return this.dataSourceName;
    }

    /**
     * Id of the connection that produced the result set, copied from the connection when the row was read.
     *
     * @return connection id; may be {@code null}
     */
    public @Nullable String getConnectionId() {
        return this.connectionId;
    }

    /**
     * The proxy configuration in effect.
     */
    public ProxyConfig getProxyConfig() {
        return this.proxyConfig;
    }

}
