package net.ttddyy.dsproxy;

import org.jspecify.annotations.Nullable;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;

/**
 * Proxy handler for {@link java.sql.ResultSet}, created by a {@link ResultSetProxyHandlerFactory}. It is the
 * {@link InvocationHandler} of the proxy {@code ResultSet}.
 *
 * <p>The proxy also implements {@link ProxyJdbcObject}, so the handler must answer its methods;
 * {@link ProxyJdbcObject#getTarget()} returns the wrapped {@code ResultSet}, and {@link NativeJdbcExtractUtils} relies
 * on it. Extending {@code net.ttddyy.dsproxy.internal.ProxyHandlerSupport}, or passing calls to a built-in handler,
 * does this.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.4.3
 */
public interface ResultSetProxyHandler extends InvocationHandler {

    /**
     * Handles one call on the proxy {@code ResultSet}. The proxy forwards every call here.
     *
     * @param proxy the proxy object the call was made on (not the target)
     * @param method the invoked {@code java.sql} / {@code javax.sql} interface method
     * @param args the call's arguments; {@code null} or empty for a no-arg method
     * @return the value to return from the proxy
     * @throws Throwable what the target or a listener threw
     */
    @Override
    @Nullable Object invoke(Object proxy, Method method, @Nullable Object @Nullable [] args) throws Throwable;

}
