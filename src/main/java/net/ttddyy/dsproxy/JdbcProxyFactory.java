package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.internal.ConnectionProxyLogic;
import net.ttddyy.dsproxy.internal.DataSourceProxyLogic;
import net.ttddyy.dsproxy.internal.StatementProxyLogic;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.internal.JdkJdbcProxyFactory;

import javax.sql.DataSource;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

/**
 * Creates the proxies for JDBC objects: the extension point for plugging in another proxy mechanism (Spring
 * {@code ProxyFactory}, ByteBuddy, ...). {@link #DEFAULT} uses {@link java.lang.reflect.Proxy}.
 *
 * <p>A custom factory creates the proxy object with its own mechanism and forwards every call on it to the matching
 * proxy logic: {@link DataSourceProxyLogic}, {@link ConnectionProxyLogic}, {@link StatementProxyLogic}, or the
 * {@link ResultSetProxyLogic} from {@code proxyConfig.getResultSetProxyLogicFactory()} /
 * {@code getGeneratedKeysProxyLogicFactory()}. For a {@code ResultSet}, call {@code factory.create(...)} with
 * {@code generatedKeys = false} from {@link #createResultSet} and {@code true} from {@link #createGeneratedKeys}; the
 * flag is what {@code ResultRowContext.isGeneratedKeys()} reports. Pass {@code proxyStatement} on unchanged: the
 * logic returns it from {@code getStatement()}. The contract:
 * <ol>
 *   <li>Pass the proxy object itself as {@code proxy}, not the target. The logic hands it to child objects, for
 *       example as the connection {@code Statement.getConnection()} returns.</li>
 *   <li>Pass a {@link java.lang.reflect.Method} that can be invoked on the real JDBC object, normally the
 *       {@code java.sql} / {@code javax.sql} interface method; the logic calls {@code method.invoke(target, args)}.</li>
 *   <li>Make the proxy implement {@link ProxyJdbcObject} as well as the JDBC interface. The {@code DataSource} proxy
 *       also implements {@link java.io.Closeable}.</li>
 *   <li>{@code args} may be {@code null} or an empty array for a no-arg method.</li>
 *   <li>Child objects are created through {@code proxyConfig.getJdbcProxyFactory()}, so one factory proxies the whole
 *       tree from {@code DataSource} down to {@code ResultSet}.</li>
 *   <li>{@link DataSourceProxyLogic} treats any no-arg method named {@code close} as {@code Closeable.close()}: it
 *       closes the target without listener callbacks. A factory that adds another interface with its own
 *       {@code close()} to the {@code DataSource} proxy gets the same handling for it.</li>
 * </ol>
 *
 * <p>Example with Spring's {@code ProxyFactory}:
 * <pre>{@code
 * public Connection createConnection(Connection connection, ConnectionInfo connectionInfo, ProxyConfig proxyConfig) {
 *     ConnectionProxyLogic logic = new ConnectionProxyLogic(connection, connectionInfo, proxyConfig);
 *     ProxyFactory factory = new ProxyFactory(ProxyJdbcObject.class, Connection.class);
 *     factory.setTarget(connection);
 *     factory.addAdvice((MethodInterceptor) invocation -> logic.invoke(
 *             ((ProxyMethodInvocation) invocation).getProxy(), invocation.getMethod(), invocation.getArguments()));
 *     return (Connection) factory.getProxy(ProxyJdbcObject.class.getClassLoader());
 * }
 * }</pre>
 *
 * <p>Spring AOP answers {@code equals} and {@code hashCode} itself, so they do not reach {@code logic.invoke}; the
 * proxy compares by Spring's rules, not by the target.
 *
 * @author Tadaya Tsuyukubo
 */
public interface JdbcProxyFactory {

    /**
     * Uses a JDK proxy by default.
     */
    JdbcProxyFactory DEFAULT = new JdkJdbcProxyFactory();


    DataSource createDataSource(DataSource dataSource, ProxyConfig proxyConfig);

    Connection createConnection(Connection connection, ConnectionInfo connectionInfo, ProxyConfig proxyConfig);

    Statement createStatement(Statement statement, ConnectionInfo connectionInfo, Connection proxyConnection,
                              ProxyConfig proxyConfig);

    PreparedStatement createPreparedStatement(PreparedStatement preparedStatement, String query,
                                              ConnectionInfo connectionInfo, Connection proxyConnection,
                                              ProxyConfig proxyConfig, boolean generateKey);

    CallableStatement createCallableStatement(CallableStatement callableStatement, String query,
                                              ConnectionInfo connectionInfo,
                                              Connection proxyConnection, ProxyConfig proxyConfig);

    /**
     * Creates a proxy for {@link ResultSet}.
     *
     * @param resultSet      the original result set
     * @param queries        queries that produced the result set
     * @param connectionInfo connection info
     * @param proxyStatement the proxy {@code Statement} that created the result set; the result set proxy returns it
     *                       from {@code getStatement()}
     * @param proxyConfig    proxy config
     * @return the result set proxy
     * @since 1.4.3
     */
    ResultSet createResultSet(ResultSet resultSet, List<QueryInfo> queries, ConnectionInfo connectionInfo, Statement proxyStatement, ProxyConfig proxyConfig);

    /**
     * Creates a proxy for generated keys represented by a {@link ResultSet}.
     *
     * @param resultSet      the original generated-keys result set
     * @param queries        queries that produced the generated keys
     * @param connectionInfo connection info
     * @param proxyStatement the proxy {@code Statement} that created the result set; the result set proxy returns it
     *                       from {@code getStatement()}
     * @param proxyConfig    proxy config
     * @return the generated-keys result set proxy
     * @since 1.4.5
     */
    ResultSet createGeneratedKeys(ResultSet resultSet, List<QueryInfo> queries, ConnectionInfo connectionInfo, Statement proxyStatement, ProxyConfig proxyConfig);

}