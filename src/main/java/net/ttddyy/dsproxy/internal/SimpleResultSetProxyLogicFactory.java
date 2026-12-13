package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.ProxyConfig;
import net.ttddyy.dsproxy.ResultSetProxyLogic;
import net.ttddyy.dsproxy.ResultSetProxyLogicFactory;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.QueryInfo;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

/**
 * Factory for creating {@link SimpleResultSetProxyLogic}.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.4.3
 */
public class SimpleResultSetProxyLogicFactory implements ResultSetProxyLogicFactory {

    @Override
    public ResultSetProxyLogic create(ResultSet resultSet, List<QueryInfo> queries, boolean generatedKeys, ConnectionInfo connectionInfo, Statement proxyStatement, ProxyConfig proxyConfig) {
        return new SimpleResultSetProxyLogic(resultSet, queries, generatedKeys, connectionInfo, proxyStatement, proxyConfig);
    }

}
