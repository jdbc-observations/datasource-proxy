package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.internal.RepeatableReadResultSetProxyLogicFactory;
import net.ttddyy.dsproxy.internal.SimpleResultSetProxyLogicFactory;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

/**
 * Factory for creating {@link ResultSetProxyLogic}, configured with {@code ProxyDataSourceBuilder.proxyResultSet(...)}
 * and {@code proxyGeneratedKeys(...)}. The built-in logic is available as {@link #DEFAULT} and
 * {@link #REPEATABLE_READ}; a custom factory typically chooses between them, for example by query, and delegates.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.4.3
 */
public interface ResultSetProxyLogicFactory {

    /**
     * Forward-only logic: passes calls through and fires {@code eachResultRow} for each row read.
     */
    ResultSetProxyLogicFactory DEFAULT = new SimpleResultSetProxyLogicFactory();

    /**
     * Repeatable-read logic: caches the rows so they can be read again, for example by a listener and then by the
     * application.
     *
     * @since 2.0.0
     */
    ResultSetProxyLogicFactory REPEATABLE_READ = new RepeatableReadResultSetProxyLogicFactory();

    /**
     * Create a logic for the given {@link ResultSet}.
     *
     * @param resultSet      actual result set
     * @param queries        queries that produced the result set; empty when unknown (e.g. {@code getGeneratedKeys()}
     *                       called before any execution). Unmodifiable.
     * @param generatedKeys  {@code true} when the result set is the generated keys of the queries
     * @param connectionInfo connection info
     * @param proxyStatement the proxy {@code Statement} that created the result set. The logic returns it from
     *                       {@code getStatement()}, as the proxy {@code Statement} returns the proxy {@code Connection}
     *                       from {@code getConnection()}; a custom logic should do the same.
     * @param proxyConfig    proxy config
     * @return logic
     */
    ResultSetProxyLogic create(ResultSet resultSet, List<QueryInfo> queries, boolean generatedKeys, ConnectionInfo connectionInfo, Statement proxyStatement, ProxyConfig proxyConfig);
}
