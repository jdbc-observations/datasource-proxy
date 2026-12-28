package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;

/**
 * One driver call seen by a {@link JdbcInterceptor}.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
public interface JdbcInvocation {

    /**
     * @return the underlying JDBC object (not the proxy)
     */
    Object getTarget();

    /**
     * @return the method to invoke on the target
     */
    Method getMethod();

    /**
     * @return a copy of the arguments {@link #proceed()} sends; changing it does not change the call
     */
    @Nullable Object @Nullable [] getArgs();

    /**
     * @return the method context listeners receive; do not modify it. Result and throwable are not set yet.
     */
    MethodExecutionContext getMethodContext();

    /**
     * @return the query context for {@code Statement} execution methods, otherwise {@code null}. Result and
     * throwable are not set yet.
     */
    @Nullable QueryExecutionContext getQueryContext();

    /**
     * Continue with the next interceptor, or call the driver when this is the last one. May be called more than once;
     * each call runs the inner interceptors and the driver again.
     *
     * @return the result of the call
     * @throws Throwable what the driver or an inner interceptor threw (never wrapped in
     *                   {@link java.lang.reflect.InvocationTargetException})
     */
    @Nullable Object proceed() throws Throwable;

}
