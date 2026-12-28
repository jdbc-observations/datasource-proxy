package net.ttddyy.dsproxy;

/**
 * Kind of {@link java.sql.ResultSet} proxy, for result sets and for generated keys.
 *
 * <p>Custom per-{@code ResultSet} behavior goes in a {@link JdbcInterceptor} or a
 * {@link net.ttddyy.dsproxy.listener.ProxyDataSourceListener#eachResultRow eachResultRow} listener.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
public enum ResultSetProxyMode {

    /**
     * Forward-only proxy: passes calls through and fires {@code eachResultRow} for each row read.
     */
    SIMPLE,

    /**
     * Repeatable-read proxy: caches the rows so they can be read again, for example by a listener and then by the
     * application.
     */
    REPEATABLE_READ

}
