package net.ttddyy.dsproxy.proxy;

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
 * Proxy logic implementation for {@link DataSource} methods.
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

    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        // Closeable/AutoCloseable#close: forwarded to the target without listener callbacks, as in 1.x
        if ("close".equals(method.getName()) && method.getParameterCount() == 0) {
            close();
            return null;
        }
        return proceedMethodExecution(this.proxyConfig, this.dataSource, null, proxy, method, args);
    }

    @Override
    protected @Nullable Object performProxyLogic(Object proxy, Method method, @Nullable Object @Nullable [] args, MethodExecutionContext methodContext) throws Throwable {
        JdbcProxyFactory jdbcProxyFactory = this.proxyConfig.getJdbcProxyFactory();
        ConnectionIdManager connectionIdManager = this.proxyConfig.getConnectionIdManager();

        final String methodName = method.getName();
        if (isCommonMethod(methodName)) {
            return handleCommonMethod(methodName, this.dataSource, this.proxyConfig, args);
        }

        final Object retVal = proceedExecution(method, this.dataSource, args);

        if ("getConnection".equals(methodName)) {
            Connection conn = (Connection) retVal;
            String connId = connectionIdManager.getId(conn);
            ConnectionInfo connectionInfo = new ConnectionInfo();
            connectionInfo.setConnectionId(connId);
            connectionInfo.setDataSourceName(this.proxyConfig.getDataSourceName());
            if (this.proxyConfig.isRetrieveIsolationLevel()) {
                connectionInfo.setIsolationLevel(conn.getTransactionIsolation());
            }

            // Make ConnectionInfo available in the afterMethod() callback.
            methodContext.setConnectionInfo(connectionInfo);

            return jdbcProxyFactory.createConnection((Connection) retVal, connectionInfo, this.proxyConfig);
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
