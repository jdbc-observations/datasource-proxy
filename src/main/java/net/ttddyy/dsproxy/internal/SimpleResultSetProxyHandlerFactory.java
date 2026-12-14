package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.ProxyConfig;
import net.ttddyy.dsproxy.ResultSetProxyHandler;
import net.ttddyy.dsproxy.ResultSetProxyHandlerFactory;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.QueryInfo;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

/**
 * Factory for creating {@link SimpleResultSetProxyHandler}.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.4.3
 */
public class SimpleResultSetProxyHandlerFactory implements ResultSetProxyHandlerFactory {

    @Override
    public ResultSetProxyHandler create(ResultSet resultSet, List<QueryInfo> queries, boolean generatedKeys, ConnectionInfo connectionInfo, Statement proxyStatement, ProxyConfig proxyConfig) {
        return new SimpleResultSetProxyHandler(resultSet, queries, generatedKeys, connectionInfo, proxyStatement, proxyConfig);
    }

}
