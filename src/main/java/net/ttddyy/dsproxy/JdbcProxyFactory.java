package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.internal.JdkJdbcProxyFactory;

import java.lang.reflect.InvocationHandler;

/**
 * Creates the proxy objects for JDBC objects: the extension point for plugging in another proxy mechanism (Spring
 * {@code ProxyFactory}, ByteBuddy, ...). {@link #DEFAULT} uses {@link java.lang.reflect.Proxy}.
 *
 * <p>datasource-proxy builds the handler for each JDBC object and asks the factory only for a proxy that forwards every
 * call to that handler, given as a standard {@link InvocationHandler}. One factory proxies the whole tree from
 * {@code DataSource} down to {@code ResultSet}. The contract:
 * <ol>
 *   <li>The proxy implements {@code jdbcType} and every interface in {@code extraInterfaces}. datasource-proxy always
 *       passes {@link ProxyJdbcObject}, and {@link java.io.Closeable} for the {@code DataSource} proxy.</li>
 *   <li>Every call on the proxy goes to {@code handler.invoke(proxy, method, args)}, where {@code proxy} is the proxy
 *       object itself, not the target: the handler hands it to child objects, for example as the connection
 *       {@code Statement.getConnection()} returns.</li>
 *   <li>{@code method} can be invoked on the target, normally the {@code java.sql} / {@code javax.sql} interface
 *       method; the handler calls {@code method.invoke(target, args)}. {@code args} may be {@code null} or an empty
 *       array for a no-arg method.</li>
 * </ol>
 *
 * <p>Example with Spring's {@code ProxyFactory}:
 * <pre>{@code
 * public <T> T createProxy(Object target, InvocationHandler handler, Class<T> jdbcType, Class<?>... extraInterfaces) {
 *     ProxyFactory factory = new ProxyFactory();  // not new ProxyFactory(jdbcType): that is the target constructor
 *     factory.addInterface(jdbcType);
 *     for (Class<?> extra : extraInterfaces) {
 *         factory.addInterface(extra);
 *     }
 *     factory.setTarget(target);
 *     factory.addAdvice((MethodInterceptor) invocation -> handler.invoke(
 *             ((ProxyMethodInvocation) invocation).getProxy(), invocation.getMethod(), invocation.getArguments()));
 *     return jdbcType.cast(factory.getProxy(ProxyJdbcObject.class.getClassLoader()));
 * }
 * }</pre>
 *
 * <p>Spring AOP answers {@code equals} and {@code hashCode} itself, so they do not reach the handler; the proxy
 * compares by Spring's rules, not by the target.
 *
 * @author Tadaya Tsuyukubo
 */
public interface JdbcProxyFactory {

    /**
     * Uses a JDK proxy by default.
     */
    JdbcProxyFactory DEFAULT = new JdkJdbcProxyFactory();

    /**
     * Create a proxy that implements {@code jdbcType} and {@code extraInterfaces} and forwards every call to
     * {@code handler}.
     *
     * @param target          the JDBC object being proxied
     * @param handler         receives every call on the proxy, with the proxy object itself as {@code proxy}
     * @param jdbcType        the JDBC interface of the proxy, e.g. {@code Connection.class}
     * @param extraInterfaces further interfaces the proxy must implement
     * @param <T>             the JDBC interface type
     * @return the proxy
     * @since 2.0.0
     */
    <T> T createProxy(Object target, InvocationHandler handler, Class<T> jdbcType, Class<?>... extraInterfaces);

}
