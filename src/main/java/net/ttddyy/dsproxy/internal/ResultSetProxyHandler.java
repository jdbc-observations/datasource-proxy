package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.ProxyConfig;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.ResultSetProxyMode;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;

import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.Objects;

/**
 * Proxy handler for {@link ResultSet} and generated keys: delegates calls to the actual {@link ResultSet} (through the
 * {@link net.ttddyy.dsproxy.JdbcInterceptor}s) and fires {@code eachResultRow} for each row read. With a
 * {@link RepeatableReadCache} ({@link ResultSetProxyMode#REPEATABLE_READ}) the rows can be read again.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
public final class ResultSetProxyHandler extends ProxyHandlerSupport {

    private final ResultSet resultSet;
    private final List<QueryInfo> queries;
    private final boolean generatedKeys;
    private final ConnectionInfo connectionInfo;
    private final Statement proxyStatement;
    private final ProxyConfig proxyConfig;
    private final @Nullable RepeatableReadCache cache;
    private int rowCount;

    /**
     * @param resultSet      the original result set
     * @param queries        queries that produced the result set
     * @param generatedKeys  {@code true} when the result set is the generated keys of the queries
     * @param connectionInfo connection info
     * @param proxyStatement the proxy {@code Statement} that created the result set; returned from {@code getStatement()};
     *                       required with a cache
     * @param proxyConfig    proxy config
     * @param cache          row cache for repeatable read; {@code null} for forward-only
     */
    public ResultSetProxyHandler(ResultSet resultSet, List<QueryInfo> queries, boolean generatedKeys,
                                 ConnectionInfo connectionInfo, Statement proxyStatement, ProxyConfig proxyConfig,
                                 @Nullable RepeatableReadCache cache) {
        this.resultSet = resultSet;
        this.queries = queries;
        this.generatedKeys = generatedKeys;
        this.connectionInfo = connectionInfo;
        // repeatable read always required it (its former builder); forward-only accepted null, kept as is
        this.proxyStatement = cache != null ? Objects.requireNonNull(proxyStatement, "proxyStatement") : proxyStatement;
        this.proxyConfig = proxyConfig;
        this.cache = cache;
    }

    /**
     * Create a handler for the given mode; {@link ResultSetProxyMode#REPEATABLE_READ} reads the column labels from the
     * result set's metadata.
     */
    public static ResultSetProxyHandler create(ResultSetProxyMode mode, ResultSet resultSet, List<QueryInfo> queries,
                                               boolean generatedKeys, ConnectionInfo connectionInfo,
                                               Statement proxyStatement, ProxyConfig proxyConfig) {
        RepeatableReadCache cache = mode == ResultSetProxyMode.REPEATABLE_READ ? RepeatableReadCache.from(resultSet) : null;
        return new ResultSetProxyHandler(resultSet, queries, generatedKeys, connectionInfo, proxyStatement, proxyConfig, cache);
    }

    @Override
    public @Nullable Object invoke(Object proxy, Method method, @Nullable Object @Nullable [] args) throws Throwable {
        int cachedRows = this.cache != null ? this.cache.rowCount() : 0;
        Object result = proceedMethodExecution(this.proxyConfig, this.resultSet, this.connectionInfo, proxy, method, args);
        boolean replay = this.cache != null && this.cache.rowCount() == cachedRows;  // no new row from the driver
        // no row hook on replay; checks the method as called, not a beforeMethod replacement (intentional)
        if (!replay && "next".equals(method.getName()) && Boolean.TRUE.equals(result)) {
            fireEachResultRow(this.proxyConfig, (ResultSet) proxy, ++this.rowCount, this.queries, this.generatedKeys, this.connectionInfo);
        }
        return result;
    }

    @Override
    protected ProxyConfig proxyConfig() {
        return this.proxyConfig;
    }

    @Override
    protected @Nullable Object performProxyHandler(Object proxy, Method method, @Nullable Object[] args, MethodExecutionContext methodContext) throws Throwable {
        final String methodName = method.getName();
        if (isCommonMethod(methodName)) {
            return handleCommonMethod(methodName, this.resultSet, this.proxyConfig, args);
        }
        if ("getStatement".equals(methodName)) {
            proceedExecution(method, this.resultSet, args, methodContext, null);  // keep the driver's checks, e.g. closed result set
            return this.proxyStatement;
        }
        if (this.cache != null) {
            return this.cache.handle(this, method, args, methodContext);
        }
        return proceedExecution(method, this.resultSet, args, methodContext, null);
    }

}
