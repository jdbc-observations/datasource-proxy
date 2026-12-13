package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.JdbcProxyFactory;
import net.ttddyy.dsproxy.ProxyConfig;
import net.ttddyy.dsproxy.ResultSetProxyLogic;
import net.ttddyy.dsproxy.ResultSetProxyLogicFactory;

import org.jspecify.annotations.Nullable;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;

import java.lang.reflect.Method;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

/**
 * Default {@link ResultSetProxyLogic}: delegates every call to the actual {@link ResultSet} and fires
 * {@code eachResultRow} for each row read. Part of the extension point (see {@link JdbcProxyFactory}).
 *
 * <p>Usually created by {@link ResultSetProxyLogicFactory#DEFAULT}; the constructor takes the same arguments as
 * {@link ResultSetProxyLogicFactory#create}.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.4.3
 */
public class SimpleResultSetProxyLogic extends ProxyLogicSupport implements ResultSetProxyLogic {

    private final ResultSet resultSet;
    private final List<QueryInfo> queries;
    private final boolean generatedKeys;
    private final ConnectionInfo connectionInfo;
    private final Statement proxyStatement;
    private final ProxyConfig proxyConfig;
    private int rowCount;

    /**
     * @param resultSet      the original result set
     * @param queries        queries that produced the result set
     * @param generatedKeys  {@code true} when the result set is the generated keys of the queries
     * @param connectionInfo connection info
     * @param proxyStatement the proxy {@code Statement} that created the result set; returned from {@code getStatement()}
     * @param proxyConfig    proxy config
     * @since 2.0.0
     */
    public SimpleResultSetProxyLogic(ResultSet resultSet, List<QueryInfo> queries, boolean generatedKeys, ConnectionInfo connectionInfo, Statement proxyStatement, ProxyConfig proxyConfig) {
        this.resultSet = resultSet;
        this.queries = queries;
        this.generatedKeys = generatedKeys;
        this.connectionInfo = connectionInfo;
        this.proxyStatement = proxyStatement;
        this.proxyConfig = proxyConfig;
    }

    @Override
    public @Nullable Object invoke(Object proxy, Method method, @Nullable Object @Nullable [] args) throws Throwable {
        Object result = proceedMethodExecution(this.proxyConfig, this.resultSet, this.connectionInfo, proxy, method, args);
        // checks the method as called, not a beforeMethod replacement (intentional)
        if ("next".equals(method.getName()) && Boolean.TRUE.equals(result)) {
            fireEachResultRow(this.proxyConfig, (ResultSet) proxy, ++this.rowCount, this.queries, this.generatedKeys, this.connectionInfo);
        }
        return result;
    }

    @Override
    protected @Nullable Object performProxyLogic(Object proxy, Method method, @Nullable Object[] args, MethodExecutionContext methodContext) throws Throwable {
        final String methodName = method.getName();
        if (isCommonMethod(methodName)) {
            return handleCommonMethod(methodName, this.resultSet, this.proxyConfig, args);
        }
        if ("getStatement".equals(methodName)) {
            proceedExecution(method, this.resultSet, args);  // keep the driver's checks, e.g. closed result set
            return this.proxyStatement;
        }
        return proceedExecution(method, this.resultSet, args);
    }

}
