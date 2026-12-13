package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.JdbcProxyFactory;
import net.ttddyy.dsproxy.ProxyConfig;
import net.ttddyy.dsproxy.ProxyJdbcObject;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.listener.ResultRowContext;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Wrapper;
import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * Parent class of the built-in proxy logic classes: runs {@code beforeMethod} / {@code afterMethod} around each call
 * and answers the {@link ProxyJdbcObject} and {@link java.sql.Wrapper} methods. Integrations use the concrete logic
 * classes through {@link JdbcProxyFactory}; subclassing this class is not needed for that.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.10
 */
public abstract class ProxyLogicSupport {

    protected static final Set<String> COMMON_METHOD_NAMES = Set.of(
                    "getTarget", "getProxyConfig",
                    "getDataSourceName",
                    "unwrap", "isWrapperFor",
                    "toString", "equals", "hashCode");


    protected boolean isCommonMethod(String methodName) {
        return COMMON_METHOD_NAMES.contains(methodName);
    }

    protected Object handleCommonMethod(String methodName, Object original, ProxyConfig proxyConfig, @Nullable Object[] args) throws SQLException {
        if ("toString".equals(methodName)) {
            // special treat for toString method
            final StringBuilder sb = new StringBuilder();
            sb.append(original.getClass().getSimpleName());
            sb.append(" [");
            sb.append(original);
            sb.append("]");
            return sb.toString(); // differentiate toString message.
        } else if ("equals".equals(methodName)) {
            // when target is a proxy, also compares the proxied object
            Object other = args[0];  // equals(Object): args array always present
            return original.equals(other) || ((other instanceof ProxyJdbcObject) && (original.equals(((ProxyJdbcObject) other).getTarget())));
        } else if ("hashCode".equals(methodName)) {
            return original.hashCode();
        } else if ("getDataSourceName".equals(methodName)) {
            return proxyConfig.getDataSourceName();
        } else if ("getTarget".equals(methodName)) {
            return original;  // ProxyJdbcObject interface has a method to return original object.
        } else if ("getProxyConfig".equals(methodName)) {
            return proxyConfig;
        } else if ("unwrap".equals(methodName)) {
            final Class<?> clazz = (Class<?>) args[0];
            return ((Wrapper) original).unwrap(clazz);
        } else if ("isWrapperFor".equals(methodName)) {
            final Class<?> clazz = (Class<?>) args[0];
            return ((Wrapper) original).isWrapperFor(clazz);
        }
        throw new IllegalStateException(methodName + " does not match with " + COMMON_METHOD_NAMES);
    }

    /**
     * Invoke the method on target object.
     */
    protected @Nullable Object proceedExecution(Method method, Object target, @Nullable Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException ex) {
            throw ex.getTargetException();
        }
    }

    /**
     * Populates {@link MethodExecutionContext} and invokes the before- and after-method callbacks.
     */
    protected @Nullable Object proceedMethodExecution(ProxyConfig proxyConfig, Object original, @Nullable ConnectionInfo connectionInfo,
                                            Object proxy, Method method, @Nullable Object @Nullable [] args) throws Throwable {
        MethodExecutionContext methodContext = MethodExecutionContext.Builder.create()
                .target(original)
                .proxy(proxy)
                .method(method)
                .methodArgs(args)
                .connectionInfo(connectionInfo)
                .proxyConfig(proxyConfig)
                .build();

        ProxyDataSourceListener listener = proxyConfig.getListener();
        listener.beforeMethod(methodContext);

        // method and args may be replaced in beforeMethod
        Method methodToInvoke = Objects.requireNonNull(methodContext.getMethod(), "beforeMethod must not clear the method");
        @Nullable Object[] methodArgsToInvoke = methodContext.getMethodArgs();

        final long startNanos = System.nanoTime();
        Object result = null;
        Throwable thrown = null;
        try {
            result = performProxyLogic(proxy, methodToInvoke, methodArgsToInvoke, methodContext);
        } catch (Throwable throwable) {
            thrown = throwable;
            throw throwable;
        } finally {
            methodContext.setElapsedTime(Duration.ofNanos(System.nanoTime() - startNanos));
            methodContext.setResult(result);
            methodContext.setThrowable(thrown);

            try {
                listener.afterMethod(methodContext);
            } catch (Throwable listenerException) {
                if (thrown == null) {
                    throw listenerException;
                }
                // keep the JDBC exception; the listener's exception must not hide it
                if (listenerException != thrown) {
                    thrown.addSuppressed(listenerException);
                }
            }
        }
        return result;
    }

    /**
     * Builds a {@link ResultRowContext} and invokes {@link ProxyDataSourceListener#eachResultRow(ResultRowContext)}.
     *
     * @since 2.0.0
     */
    protected void fireEachResultRow(ProxyConfig proxyConfig, ResultSet proxy, int rowNumber, List<QueryInfo> queries,
                                     boolean generatedKeys, ConnectionInfo connectionInfo) {
        proxyConfig.getListener().eachResultRow(new ResultRowContext(proxy, rowNumber, queries, generatedKeys,
                connectionInfo.getDataSourceName(), connectionInfo.getConnectionId(), proxyConfig));
    }

    protected abstract @Nullable Object performProxyLogic(Object proxy, Method method, @Nullable Object[] args,
                                                MethodExecutionContext methodContext) throws Throwable;

}
