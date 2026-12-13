package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.ProxyConfig;
import net.ttddyy.dsproxy.ProxyJdbcObject;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.ResultSetProxyLogicFactory;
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
 * Builds the proxy logic for each JDBC object and has the configured
 * {@link net.ttddyy.dsproxy.JdbcProxyFactory} wrap it in a proxy.
 *
 * @author Tadaya Tsuyukubo
 */
public final class JdbcProxies {

    private JdbcProxies() {
    }

    public static DataSource createDataSource(DataSource dataSource, ProxyConfig proxyConfig) {
        DataSourceProxyLogic logic = new DataSourceProxyLogic(dataSource, proxyConfig);
        // DataSource has no close(); Closeable lets Spring's shutdown and try-with-resources close the pool
        return proxyConfig.getJdbcProxyFactory().createProxy(dataSource, logic::invoke, DataSource.class,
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
        ConnectionProxyLogic logic = new ConnectionProxyLogic(connection, connectionInfo, proxyConfig);
        return proxyConfig.getJdbcProxyFactory().createProxy(connection, logic::invoke, Connection.class,
                ProxyJdbcObject.class);
    }

    public static Statement createStatement(Statement statement, ConnectionInfo connectionInfo,
                                            Connection proxyConnection, ProxyConfig proxyConfig) {
        StatementProxyLogic logic = StatementProxyLogic.Builder.create()
                .statement(statement, StatementType.STATEMENT)
                .connectionInfo(connectionInfo)
                .proxyConnection(proxyConnection)
                .proxyConfig(proxyConfig)
                .build();
        return proxyConfig.getJdbcProxyFactory().createProxy(statement, logic::invoke, Statement.class,
                ProxyJdbcObject.class);
    }

    public static PreparedStatement createPreparedStatement(PreparedStatement preparedStatement, String query,
                                                            ConnectionInfo connectionInfo, Connection proxyConnection,
                                                            ProxyConfig proxyConfig, boolean generateKey) {
        StatementProxyLogic logic = StatementProxyLogic.Builder.create()
                .statement(preparedStatement, StatementType.PREPARED)
                .query(query)
                .connectionInfo(connectionInfo)
                .proxyConnection(proxyConnection)
                .proxyConfig(proxyConfig)
                .generateKey(generateKey)
                .build();
        return proxyConfig.getJdbcProxyFactory().createProxy(preparedStatement, logic::invoke,
                PreparedStatement.class, ProxyJdbcObject.class);
    }

    public static CallableStatement createCallableStatement(CallableStatement callableStatement, String query,
                                                            ConnectionInfo connectionInfo, Connection proxyConnection,
                                                            ProxyConfig proxyConfig) {
        StatementProxyLogic logic = StatementProxyLogic.Builder.create()
                .statement(callableStatement, StatementType.CALLABLE)
                .query(query)
                .connectionInfo(connectionInfo)
                .proxyConnection(proxyConnection)
                .proxyConfig(proxyConfig)
                .build();
        return proxyConfig.getJdbcProxyFactory().createProxy(callableStatement, logic::invoke,
                CallableStatement.class, ProxyJdbcObject.class);
    }

    public static ResultSet createResultSet(ResultSet resultSet, List<QueryInfo> queries, ConnectionInfo connectionInfo,
                                            Statement proxyStatement, ProxyConfig proxyConfig) {
        ResultSetProxyLogicFactory factory = Objects.requireNonNull(proxyConfig.getResultSetProxyLogicFactory(),
                "result set proxy is not enabled");
        return createResultSet(factory, resultSet, queries, false, connectionInfo, proxyStatement, proxyConfig);
    }

    public static ResultSet createGeneratedKeys(ResultSet resultSet, List<QueryInfo> queries,
                                                ConnectionInfo connectionInfo, Statement proxyStatement,
                                                ProxyConfig proxyConfig) {
        ResultSetProxyLogicFactory factory = Objects.requireNonNull(proxyConfig.getGeneratedKeysProxyLogicFactory(),
                "generated keys proxy is not enabled");
        return createResultSet(factory, resultSet, queries, true, connectionInfo, proxyStatement, proxyConfig);
    }

    private static ResultSet createResultSet(ResultSetProxyLogicFactory factory, ResultSet resultSet,
                                             List<QueryInfo> queries, boolean generatedKeys,
                                             ConnectionInfo connectionInfo, Statement proxyStatement,
                                             ProxyConfig proxyConfig) {
        var logic = factory.create(resultSet, queries, generatedKeys, connectionInfo, proxyStatement, proxyConfig);
        return proxyConfig.getJdbcProxyFactory().createProxy(resultSet, logic::invoke, ResultSet.class,
                ProxyJdbcObject.class);
    }

}
