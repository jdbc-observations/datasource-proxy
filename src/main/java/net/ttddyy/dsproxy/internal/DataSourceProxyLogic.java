package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.JdbcProxyFactory;
import net.ttddyy.dsproxy.ProxyConfig;

import static net.ttddyy.dsproxy.internal.Nulls.castToNonNull;
import org.jspecify.annotations.Nullable;


import net.ttddyy.dsproxy.ConnectionIdManager;
import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;

import javax.sql.DataSource;
import java.io.Closeable;
import java.io.IOException;
import java.lang.reflect.Method;
import java.sql.Connection;

/**
 * Proxy logic for {@link DataSource}: part of the extension point (see {@link JdbcProxyFactory}).
 *
 * <p>Create one per proxy with {@link #DataSourceProxyLogic(DataSource, ProxyConfig)}. {@code getConnection} returns a
 * connection proxy made by {@code proxyConfig.getJdbcProxyFactory()}; {@code close()} closes the target (or what it
 * wraps) without listener callbacks.
 *
 * <p>Why the {@code DataSource} proxy implements {@link java.io.Closeable}: {@code close()} on {@code Connection},
 * {@code Statement} and {@code ResultSet} is part of the JDBC interface, but {@link DataSource} has no {@code close()}
 * at all. The proxy adds one by implementing {@code Closeable}, so that Spring's shutdown and try-with-resources can
 * close the pool behind it. Because the target may not be closeable itself, {@code close()} closes the target if it
 * is {@code Closeable} / {@code AutoCloseable}, otherwise what it wraps ({@code isWrapperFor} + {@code unwrap}), and
 * otherwise does nothing.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.2
 */
public class DataSourceProxyLogic extends ProxyLogicSupport {

    private final DataSource dataSource;
    private final ProxyConfig proxyConfig;

    public DataSourceProxyLogic(DataSource dataSource, ProxyConfig proxyConfig) {
        this.dataSource = dataSource;
        this.proxyConfig = proxyConfig;
    }

    /**
     * Handles one call on the proxy {@code DataSource}. A {@link JdbcProxyFactory} forwards every call here, for example by
     * passing {@code logic::invoke} as a {@link java.lang.reflect.InvocationHandler}.
     *
     * @param proxy the proxy object the call was made on (not the target)
     * @param method the invoked {@code java.sql} / {@code javax.sql} interface method
     * @param args the call's arguments; {@code null} or empty for a no-arg method
     * @return the value to return from the proxy
     * @throws Throwable what the target or a listener threw
     */
    public @Nullable Object invoke(Object proxy, Method method, @Nullable Object @Nullable [] args) throws Throwable {
        // Closeable/AutoCloseable#close: forwarded to the target without listener callbacks, as in 1.x
        if ("close".equals(method.getName()) && method.getParameterCount() == 0) {
            close();
            return null;
        }
        return proceedMethodExecution(this.proxyConfig, this.dataSource, null, proxy, method, args);
    }

    @Override
    protected @Nullable Object performProxyLogic(Object proxy, Method method, @Nullable Object[] args, MethodExecutionContext methodContext) throws Throwable {
        JdbcProxyFactory jdbcProxyFactory = this.proxyConfig.getJdbcProxyFactory();
        ConnectionIdManager connectionIdManager = this.proxyConfig.getConnectionIdManager();

        final String methodName = method.getName();
        if (isCommonMethod(methodName)) {
            return handleCommonMethod(methodName, this.dataSource, this.proxyConfig, args);
        }

        final Object retVal = proceedExecution(method, this.dataSource, args);

        if ("getConnection".equals(methodName)) {
            Connection conn = castToNonNull((Connection) retVal);  // JDBC: never null
            String connId = connectionIdManager.getId(conn);
            ConnectionInfo connectionInfo = new ConnectionInfo();
            connectionInfo.setConnectionId(connId);
            connectionInfo.setDataSourceName(this.proxyConfig.getDataSourceName());
            if (this.proxyConfig.isRetrieveIsolationLevel()) {
                connectionInfo.setIsolationLevel(conn.getTransactionIsolation());
            }

            // Make ConnectionInfo available in the afterMethod() callback.
            methodContext.setConnectionInfo(connectionInfo);

            return jdbcProxyFactory.createConnection(conn, connectionInfo, this.proxyConfig);
        }

        return retVal;
    }

    private void close() throws IOException {
        try {
            if (this.dataSource instanceof AutoCloseable closeable) {  // Closeable extends AutoCloseable
                closeable.close();
            } else if (this.dataSource.isWrapperFor(Closeable.class)) {
                this.dataSource.unwrap(Closeable.class).close();
            } else if (this.dataSource.isWrapperFor(AutoCloseable.class)) {
                this.dataSource.unwrap(AutoCloseable.class).close();
            }
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

}
