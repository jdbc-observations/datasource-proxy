package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.internal.SimpleResultSetProxyLogicFactory;

import org.jspecify.annotations.Nullable;
import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.QueryInfo;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

/**
 * Factory for creating {@link ResultSetProxyLogic}. A {@link JdbcProxyFactory} gets the configured one from
 * {@code proxyConfig.getResultSetProxyLogicFactory()} (or {@code getGeneratedKeysProxyLogicFactory()}) and forwards
 * calls on its {@code ResultSet} proxy to {@code factory.create(...)::invoke}.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.4.3
 */
public interface ResultSetProxyLogicFactory {

    ResultSetProxyLogicFactory DEFAULT = new SimpleResultSetProxyLogicFactory();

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
