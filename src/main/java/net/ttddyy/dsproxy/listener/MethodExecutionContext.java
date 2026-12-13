package net.ttddyy.dsproxy.listener;

import org.jspecify.annotations.Nullable;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.proxy.ProxyJdbcObject;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * POJO to hold values for JDBC API invocations.
 *
 * @author Tadaya Tsuyukubo
 * @see ProxyDataSourceListener
 * @since 1.4.3
 */
public class MethodExecutionContext {

    private static final Object[] EMPTY_ARGS = new Object[0];

    public static class Builder {
        private @Nullable Object target;
        private @Nullable Method method;
        private @Nullable Object[] methodArgs = EMPTY_ARGS;
        private @Nullable Object result;
        private @Nullable Throwable throwable;
        private Duration elapsedTime = Duration.ZERO;
        private @Nullable ConnectionInfo connectionInfo;
        private @Nullable ProxyConfig proxyConfig;
        private @Nullable Object proxy;

        public static Builder create() {
            return new Builder();
        }

        public MethodExecutionContext build() {
            MethodExecutionContext context = new MethodExecutionContext();
            context.target = this.target;
            context.method = this.method;
            context.methodArgs = this.methodArgs;
            context.result = this.result;
            context.throwable = this.throwable;
            context.elapsedTime = this.elapsedTime;
            context.connectionInfo = this.connectionInfo;
            context.proxyConfig = this.proxyConfig;
            context.proxy = this.proxy;
            return context;
        }

        public Builder target(Object target) {
            this.target = target;
            return this;
        }

        public Builder method(Method method) {
            this.method = method;
            return this;
        }

        public Builder methodArgs(@Nullable Object @Nullable [] methodArgs) {
            this.methodArgs = methodArgs == null ? EMPTY_ARGS : methodArgs;
            return this;
        }

        public Builder result(@Nullable Object result) {
            this.result = result;
            return this;
        }

        public Builder throwable(@Nullable Throwable throwable) {
            this.throwable = throwable;
            return this;
        }

        public Builder elapsedTime(Duration elapsedTime) {
            this.elapsedTime = elapsedTime;
            return this;
        }

        public Builder connectionInfo(@Nullable ConnectionInfo connectionInfo) {
            this.connectionInfo = connectionInfo;
            return this;
        }

        public Builder proxyConfig(ProxyConfig proxyConfig) {
            this.proxyConfig = proxyConfig;
            return this;
        }

        public Builder proxy(Object proxy) {
            this.proxy = proxy;
            return this;
        }
    }


    private @Nullable Object target;
    private @Nullable Method method;
    private @Nullable Object[] methodArgs = EMPTY_ARGS;
    private @Nullable Object result;
    private @Nullable Throwable throwable;
    private Duration elapsedTime = Duration.ZERO;
    private @Nullable ConnectionInfo connectionInfo;
    private @Nullable ProxyConfig proxyConfig;
    private @Nullable Object proxy;
    private Map<String, Object> customValues = new HashMap<>();

    /**
     * The original (non-proxy) object the method is invoked on.
     *
     * @see #getProxy()
     */
    public @Nullable Object getTarget() {
        return target;
    }

    public void setTarget(@Nullable Object target) {
        this.target = target;
    }

    public @Nullable Method getMethod() {
        return method;
    }

    /**
     * Set a method to invoke.
     *
     * If new method is set on {@link ProxyDataSourceListener#beforeMethod(MethodExecutionContext)}, the newly set
     * method will be invoked.
     *
     * @param method a method to invoke
     */
    public void setMethod(@Nullable Method method) {
        this.method = method;
    }

    /**
     * Returns the method parameters. Never {@code null}; empty for a method without parameters.
     *
     * @return method parameters
     */
    public @Nullable Object[] getMethodArgs() {
        return methodArgs;
    }

    /**
     * Set method parameters to invoke.
     *
     * If new method parameters are set on {@link ProxyDataSourceListener#beforeMethod(MethodExecutionContext)},
     * newly set parameters will be invoked. {@code null} is stored as an empty array.
     *
     * @param methodArgs method parameters
     */
    public void setMethodArgs(@Nullable Object @Nullable [] methodArgs) {
        this.methodArgs = methodArgs == null ? EMPTY_ARGS : methodArgs;
    }

    /**
     * Value returned to the caller. Connections from {@code getConnection} and statements from {@code createStatement},
     * {@code prepareStatement} or {@code prepareCall} are proxies; a {@code ResultSet} is the proxy when result set or
     * generated-keys proxying is enabled. Anything else, such as {@code ResultSet#getStatement}, {@code DatabaseMetaData}
     * or the result of {@code unwrap}, is returned as is.
     */
    public @Nullable Object getResult() {
        return result;
    }

    public void setResult(@Nullable Object result) {
        this.result = result;
    }

    public @Nullable Throwable getThrowable() {
        return throwable;
    }

    public void setThrowable(@Nullable Throwable throwable) {
        this.throwable = throwable;
    }

    /**
     * Returns the time taken to execute the method.
     *
     * <p>Measured with {@link System#nanoTime()}.
     *
     * @return elapsed time for the method execution
     */
    public Duration getElapsedTime() {
        return this.elapsedTime;
    }

    public void setElapsedTime(Duration elapsedTime) {
        this.elapsedTime = elapsedTime;
    }

    /**
     * @since 1.4.4
     */
    public @Nullable ConnectionInfo getConnectionInfo() {
        return connectionInfo;
    }

    /**
     * @since 1.4.4
     */
    public void setConnectionInfo(@Nullable ConnectionInfo connectionInfo) {
        this.connectionInfo = connectionInfo;
    }

    /**
     * Read from the live {@link ConnectionInfo}; {@code null} when there is no connection.
     *
     * @since 2.0.0
     */
    public @Nullable String getDataSourceName() {
        return this.connectionInfo == null ? null : this.connectionInfo.getDataSourceName();
    }

    /**
     * Read from the live {@link ConnectionInfo}; {@code null} when there is no connection.
     *
     * @since 2.0.0
     */
    public @Nullable String getConnectionId() {
        return this.connectionInfo == null ? null : this.connectionInfo.getConnectionId();
    }

    public @Nullable ProxyConfig getProxyConfig() {
        return proxyConfig;
    }

    public void setProxyConfig(@Nullable ProxyConfig proxyConfig) {
        this.proxyConfig = proxyConfig;
    }

    /**
     * Get the proxy object.
     *
     * @return proxy object
     * @since 1.10
     */
    public @Nullable Object getProxy() {
        return this.proxy;
    }

    public void setProxy(@Nullable Object proxy) {
        this.proxy = proxy;
    }

    /**
     * Store key/value pair.
     *
     * Mainly used for passing values between before and after listener callback.
     *
     * @param key   key
     * @param value value
     * @since 1.5.1
     */
    public void addCustomValue(String key, Object value) {
        this.customValues.put(key, value);
    }

    /**
     * @since 1.5.1
     */
    public <T> @Nullable T getCustomValue(String key, Class<T> type) {
        return type.cast(this.customValues.get(key));
    }

}
