package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.JdbcProxyFactory;
import net.ttddyy.dsproxy.ProxyJdbcObject;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;

/**
 * {@link JdbcProxyFactory} based on JDK dynamic proxies ({@link Proxy}).
 *
 * @author Tadaya Tsuyukubo
 */
public final class JdkJdbcProxyFactory implements JdbcProxyFactory {

    @Override
    public <T> T createProxy(Object target, InvocationHandler handler, Class<T> jdbcType, Class<?>... extraInterfaces) {
        Class<?>[] interfaces = new Class<?>[extraInterfaces.length + 1];
        interfaces[0] = jdbcType;
        System.arraycopy(extraInterfaces, 0, interfaces, 1, extraInterfaces.length);
        // ProxyJdbcObject's loader sees both the JDBC interfaces and ProxyJdbcObject, independent of the TCCL
        return jdbcType.cast(Proxy.newProxyInstance(ProxyJdbcObject.class.getClassLoader(), interfaces, handler));
    }

}
