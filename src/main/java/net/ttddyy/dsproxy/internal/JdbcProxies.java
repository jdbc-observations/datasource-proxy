package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.ProxyConfig;
import net.ttddyy.dsproxy.ProxyJdbcObject;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.ResultSetProxyMode;
import net.ttddyy.dsproxy.ResultSetProxyModeSelector;
import net.ttddyy.dsproxy.StatementType;

import javax.sql.DataSource;
import java.io.Closeable;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Objects;

/**
 * Builds the proxy handler for each JDBC object and has the configured
 * {@link net.ttddyy.dsproxy.JdbcProxyFactory} wrap it in a proxy.
 *
 * @author Tadaya Tsuyukubo
 */
public final class JdbcProxies {

    private JdbcProxies() {
    }

    public static DataSource createDataSource(DataSource dataSource, ProxyConfig proxyConfig) {
        DataSourceProxyHandler handler = new DataSourceProxyHandler(dataSource, proxyConfig);
        // DataSource has no close(); Closeable lets Spring's shutdown and try-with-resources close the pool
        return proxyConfig.getJdbcProxyFactory().createProxy(dataSource, handler, DataSource.class,
                ProxyJdbcObject.class, Closeable.class);
    }

    /**
     * Connection info for a connection obtained from a proxy data source: connection id from the
     * {@link net.ttddyy.dsproxy.ConnectionIdManager}, data source name, and isolation level when configured.
     */
    public static ConnectionInfo newConnectionInfo(Connection connection, ProxyConfig proxyConfig) throws SQLException {
        ConnectionInfo connectionInfo = new ConnectionInfo();
        connectionInfo.setConnectionId(proxyConfig.getConnectionIdManager().getId(connection));
        connectionInfo.setDataSourceName(proxyConfig.getDataSourceName());
        if (proxyConfig.isRetrieveIsolationLevel()) {
            connectionInfo.setIsolationLevel(connection.getTransactionIsolation());
        }
        return connectionInfo;
    }

    public static Connection createConnection(Connection connection, ConnectionInfo connectionInfo, ProxyConfig proxyConfig) {
        ConnectionProxyHandler handler = new ConnectionProxyHandler(connection, connectionInfo, proxyConfig);
        return proxyConfig.getJdbcProxyFactory().createProxy(connection, handler, Connection.class,
                ProxyJdbcObject.class);
    }

    public static Statement createStatement(Statement statement, ConnectionInfo connectionInfo,
                                            Connection proxyConnection, ProxyConfig proxyConfig) {
        StatementProxyHandler handler = StatementProxyHandler.Builder.create()
                .statement(statement, StatementType.STATEMENT)
                .connectionInfo(connectionInfo)
                .proxyConnection(proxyConnection)
                .proxyConfig(proxyConfig)
                .build();
        return proxyConfig.getJdbcProxyFactory().createProxy(statement, handler, Statement.class,
                ProxyJdbcObject.class);
    }

    public static PreparedStatement createPreparedStatement(PreparedStatement preparedStatement, String query,
                                                            ConnectionInfo connectionInfo, Connection proxyConnection,
                                                            ProxyConfig proxyConfig, boolean generateKey) {
        StatementProxyHandler handler = StatementProxyHandler.Builder.create()
                .statement(preparedStatement, StatementType.PREPARED)
                .query(query)
                .connectionInfo(connectionInfo)
                .proxyConnection(proxyConnection)
                .proxyConfig(proxyConfig)
                .generateKey(generateKey)
                .build();
        return proxyConfig.getJdbcProxyFactory().createProxy(preparedStatement, handler,
                PreparedStatement.class, ProxyJdbcObject.class);
    }

    public static CallableStatement createCallableStatement(CallableStatement callableStatement, String query,
                                                            ConnectionInfo connectionInfo, Connection proxyConnection,
                                                            ProxyConfig proxyConfig) {
        StatementProxyHandler handler = StatementProxyHandler.Builder.create()
                .statement(callableStatement, StatementType.CALLABLE)
                .query(query)
                .connectionInfo(connectionInfo)
                .proxyConnection(proxyConnection)
                .proxyConfig(proxyConfig)
                .build();
        return proxyConfig.getJdbcProxyFactory().createProxy(callableStatement, handler,
                CallableStatement.class, ProxyJdbcObject.class);
    }

    public static ResultSet createResultSet(ResultSet resultSet, List<QueryInfo> queries, ConnectionInfo connectionInfo,
                                            Statement proxyStatement, ProxyConfig proxyConfig) {
        ResultSetProxyModeSelector modeSelector = Objects.requireNonNull(proxyConfig.getResultSetProxyModeSelector(),
                "result set proxy is not enabled");
        return createResultSet(modeSelector, resultSet, queries, false, connectionInfo, proxyStatement, proxyConfig);
    }

    public static ResultSet createGeneratedKeys(ResultSet resultSet, List<QueryInfo> queries,
                                                ConnectionInfo connectionInfo, Statement proxyStatement,
                                                ProxyConfig proxyConfig) {
        ResultSetProxyModeSelector modeSelector = Objects.requireNonNull(proxyConfig.getGeneratedKeysProxyModeSelector(),
                "generated keys proxy is not enabled");
        return createResultSet(modeSelector, resultSet, queries, true, connectionInfo, proxyStatement, proxyConfig);
    }

    private static ResultSet createResultSet(ResultSetProxyModeSelector modeSelector, ResultSet resultSet,
                                             List<QueryInfo> queries, boolean generatedKeys,
                                             ConnectionInfo connectionInfo, Statement proxyStatement,
                                             ProxyConfig proxyConfig) {
        ResultSetProxyMode mode = Objects.requireNonNull(modeSelector.select(queries, generatedKeys),
                "ResultSetProxyModeSelector returned null");
        ResultSetProxyHandler handler = ResultSetProxyHandler.create(mode, resultSet, queries, generatedKeys,
                connectionInfo, proxyStatement, proxyConfig);
        return proxyConfig.getJdbcProxyFactory().createProxy(resultSet, handler, ResultSet.class,
                ProxyJdbcObject.class);
    }

}
