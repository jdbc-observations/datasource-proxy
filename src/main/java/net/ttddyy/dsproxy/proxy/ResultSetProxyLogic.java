package net.ttddyy.dsproxy.proxy;

import org.jspecify.annotations.Nullable;
import java.lang.reflect.Method;

/**
 * Proxy logic for {@link java.sql.ResultSet}: part of the extension point (see {@link JdbcProxyFactory}).
 *
 * @author Tadaya Tsuyukubo
 * @since 1.4.3
 */
public interface ResultSetProxyLogic {

    /**
     * Handles one call on the proxy {@code ResultSet}. A {@link JdbcProxyFactory} forwards every call here, for example by
     * passing {@code logic::invoke} as a {@link java.lang.reflect.InvocationHandler}.
     *
     * @param proxy the proxy object the call was made on (not the target)
     * @param method the invoked {@code java.sql} / {@code javax.sql} interface method
     * @param args the call's arguments; {@code null} or empty for a no-arg method
     * @return the value to return from the proxy
     * @throws Throwable what the target or a listener threw
     */
    @Nullable Object invoke(Object proxy, Method method, @Nullable Object @Nullable [] args) throws Throwable;

}
