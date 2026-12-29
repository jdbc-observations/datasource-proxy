package net.ttddyy.dsproxy;

import java.util.List;

/**
 * Kind of {@link java.sql.ResultSet} proxy, for result sets and for generated keys.
 *
 * <p>To choose the mode per query, use a {@link ResultSetProxyModeSelector}; a mode is a selector that always chooses
 * itself.
 *
 * <p>Custom per-{@code ResultSet} behavior goes in a {@link JdbcInterceptor} or a
 * {@link net.ttddyy.dsproxy.listener.ProxyDataSourceListener#eachResultRow eachResultRow} listener.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
public enum ResultSetProxyMode implements ResultSetProxyModeSelector {

    /**
     * Forward-only proxy: passes calls through and fires {@code eachResultRow} for each row read.
     */
    SIMPLE,

    /**
     * Repeatable-read proxy: caches the rows so they can be read again, for example by a listener and then by the
     * application.
     */
    REPEATABLE_READ;

    @Override
    public ResultSetProxyMode select(List<QueryInfo> queries, boolean generatedKeys) {
        return this;
    }

}
