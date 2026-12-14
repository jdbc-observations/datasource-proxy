package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.internal.RepeatableReadResultSetProxyHandlerFactory;
import net.ttddyy.dsproxy.internal.SimpleResultSetProxyHandlerFactory;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

/**
 * Factory for creating {@link ResultSetProxyHandler}, configured with {@code ProxyDataSourceBuilder.proxyResultSet(...)}
 * and {@code proxyGeneratedKeys(...)}. The built-in handler is available as {@link #DEFAULT} and
 * {@link #REPEATABLE_READ}; a custom factory typically chooses between them, for example by query, and delegates.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.4.3
 */
public interface ResultSetProxyHandlerFactory {

    /**
     * Forward-only handler: passes calls through and fires {@code eachResultRow} for each row read.
     */
    ResultSetProxyHandlerFactory DEFAULT = new SimpleResultSetProxyHandlerFactory();

    /**
     * Repeatable-read handler: caches the rows so they can be read again, for example by a listener and then by the
     * application.
     *
     * @since 2.0.0
     */
    ResultSetProxyHandlerFactory REPEATABLE_READ = new RepeatableReadResultSetProxyHandlerFactory();

    /**
     * Create a handler for the given {@link ResultSet}.
     *
     * @param resultSet      actual result set
     * @param queries        queries that produced the result set; empty when unknown (e.g. {@code getGeneratedKeys()}
     *                       called before any execution). Unmodifiable.
     * @param generatedKeys  {@code true} when the result set is the generated keys of the queries
     * @param connectionInfo connection info
     * @param proxyStatement the proxy {@code Statement} that created the result set. The handler returns it from
     *                       {@code getStatement()}, as the proxy {@code Statement} returns the proxy {@code Connection}
     *                       from {@code getConnection()}; a custom handler should do the same.
     * @param proxyConfig    proxy config
     * @return handler
     */
    ResultSetProxyHandler create(ResultSet resultSet, List<QueryInfo> queries, boolean generatedKeys, ConnectionInfo connectionInfo, Statement proxyStatement, ProxyConfig proxyConfig);
}
