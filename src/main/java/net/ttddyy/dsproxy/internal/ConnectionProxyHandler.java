package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.JdbcProxyFactory;
import net.ttddyy.dsproxy.ProxyConfig;


import org.jspecify.annotations.Nullable;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.transform.QueryTransformer;
import net.ttddyy.dsproxy.transform.TransformInfo;

import java.lang.reflect.Method;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Objects;

/**
 * Proxy handler for {@link Connection}, built by {@link JdbcProxies}.
 *
 * <p>Create one per proxy with {@link #ConnectionProxyHandler(Connection, ConnectionInfo, ProxyConfig)}. Statements it
 * creates are proxied through {@code proxyConfig.getJdbcProxyFactory()}.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.2
 */
public class ConnectionProxyHandler extends ProxyHandlerSupport {

    private final Connection connection;
    private final ConnectionInfo connectionInfo;
    private final ProxyConfig proxyConfig;

    public ConnectionProxyHandler(Connection connection, ConnectionInfo connectionInfo, ProxyConfig proxyConfig) {
        this.connection = connection;
        this.connectionInfo = connectionInfo;
        this.proxyConfig = proxyConfig;
    }

    /**
     * Handles one call on the proxy {@code Connection}. The proxy forwards every call here: {@link JdbcProxies} passes this handler to the
     * {@link net.ttddyy.dsproxy.JdbcProxyFactory} as the proxy's {@link java.lang.reflect.InvocationHandler}.
     *
     * @param proxyConnection the proxy object the call was made on (not the target)
     * @param method the invoked {@code java.sql} / {@code javax.sql} interface method
     * @param args the call's arguments; {@code null} or empty for a no-arg method
     * @return the value to return from the proxy
     * @throws Throwable what the target or a listener threw
     */
    @Override
    public @Nullable Object invoke(Object proxyConnection, Method method, @Nullable Object @Nullable [] args) throws Throwable {
        return proceedMethodExecution(this.proxyConfig, this.connection, this.connectionInfo, proxyConnection, method, args);
    }

    @Override
    protected ProxyConfig proxyConfig() {
        return this.proxyConfig;
    }

    @Override
    protected @Nullable Object performProxyHandler(Object proxy, Method method, @Nullable Object[] args, MethodExecutionContext methodContext) throws Throwable {
        final Connection proxyConnection = (Connection) proxy;
        final String methodName = method.getName();

        QueryTransformer queryTransformer = this.proxyConfig.getQueryTransformer();

        if (isCommonMethod(methodName)) {
            return handleCommonMethod(methodName, this.connection, this.proxyConfig, args);
        }

        if ("setTransactionIsolation".equals(methodName)) {
            this.connectionInfo.setIsolationLevel((int) Objects.requireNonNull(args[0]));  // int parameter: never null
        }

        // replace query for PreparedStatement and CallableStatement
        if ("prepareStatement".equals(methodName) || "prepareCall".equals(methodName)) {
            if (args.length > 0 && args[0] instanceof String query) {
                final Class<? extends Statement> clazz =
                        "prepareStatement".equals(methodName) ? PreparedStatement.class : CallableStatement.class;
                final TransformInfo transformInfo = new TransformInfo(clazz, this.connectionInfo.getDataSourceName(), query, false, 0);
                final String transformedQuery = queryTransformer.transformQuery(transformInfo);
                args[0] = transformedQuery;
            }
        }

        boolean isCloseMethod = "close".equals(method.getName());
        boolean isCommitMethod = "commit".equals(method.getName());
        boolean isRollbackMethod = "rollback".equals(method.getName());

        // Invoke method on original Connection.
        final Object retVal = proceedExecution(method, this.connection, args, methodContext, null);

        ConnectionInfo connectionInfo = ConnectionProxyHandler.this.connectionInfo;
        if (isCommitMethod) {
            connectionInfo.incrementCommitCount();
        } else if (isRollbackMethod) {
            connectionInfo.incrementRollbackCount();
        } else if (isCloseMethod) {
            connectionInfo.setClosed(true);
            String connId = connectionInfo.getConnectionId();
            if (connId != null) {  // a hand-built ConnectionInfo may have no id; concurrent sets reject null
                ConnectionProxyHandler.this.proxyConfig.getConnectionIdManager().addClosedId(connId);
            }
        }

        // Return a proxy when this is a call to createStatement, prepareStatement, or prepareCall.
        // Spring and Hibernate usually use prepareStatement to execute queries in batches.
        if ("createStatement".equals(methodName)) {
            // For regular statements, query transformation is handled by the statement handler.
            return JdbcProxies.createStatement(driverResult((Statement) retVal, method),
                    this.connectionInfo, proxyConnection, this.proxyConfig);
        } else if ("prepareStatement".equals(methodName)) {
            if (args.length > 0 && args[0] instanceof String query) {
                // Check whether automatic generated-key retrieval is enabled for these methods:
                //   prepareStatement(String,int), prepareStatement(String,int[]), prepareStatement(String,String[])
                final boolean generateKey = GeneratedKeysUtils.isAutoGenerateEnabledParameters(args);

                return JdbcProxies.createPreparedStatement(driverResult((PreparedStatement) retVal, method), query,
                        this.connectionInfo, proxyConnection, this.proxyConfig, generateKey);
            }
        } else if ("prepareCall".equals(methodName)) {  // For stored procedure calls.
            if (args.length > 0 && args[0] instanceof String query) {
                return JdbcProxies.createCallableStatement(driverResult((CallableStatement) retVal, method), query,
                        this.connectionInfo, proxyConnection, this.proxyConfig);
            }
        }

        return retVal;
    }

}
