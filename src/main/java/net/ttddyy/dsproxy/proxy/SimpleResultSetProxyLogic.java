package net.ttddyy.dsproxy.proxy;

import org.jspecify.annotations.Nullable;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;

import java.lang.reflect.Method;
import java.sql.ResultSet;
import java.util.List;

/**
 * Simply delegates method calls to the actual {@link ResultSet}.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.4.3
 */
public class SimpleResultSetProxyLogic extends ProxyLogicSupport implements ResultSetProxyLogic {

    private final ResultSet resultSet;
    private final List<QueryInfo> queries;
    private final boolean generatedKeys;
    private final ConnectionInfo connectionInfo;
    private final ProxyConfig proxyConfig;
    private int rowCount;

    public SimpleResultSetProxyLogic(ResultSet resultSet, List<QueryInfo> queries, boolean generatedKeys, ConnectionInfo connectionInfo, ProxyConfig proxyConfig) {
        this.resultSet = resultSet;
        this.queries = queries;
        this.generatedKeys = generatedKeys;
        this.connectionInfo = connectionInfo;
        this.proxyConfig = proxyConfig;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        Object result = proceedMethodExecution(this.proxyConfig, this.resultSet, this.connectionInfo, proxy, method, args);
        // checks the method as called, not a beforeMethod replacement (intentional)
        if ("next".equals(method.getName()) && Boolean.TRUE.equals(result)) {
            fireEachResultRow(this.proxyConfig, (ResultSet) proxy, ++this.rowCount, this.queries, this.generatedKeys, this.connectionInfo);
        }
        return result;
    }

    @Override
    protected @Nullable Object performProxyLogic(Object proxy, Method method, @Nullable Object @Nullable [] args, MethodExecutionContext methodContext) throws Throwable {
        final String methodName = method.getName();
        if (isCommonMethod(methodName)) {
            return handleCommonMethod(methodName, this.resultSet, this.proxyConfig, args);
        }
        return proceedExecution(method, this.resultSet, args);
    }

}
