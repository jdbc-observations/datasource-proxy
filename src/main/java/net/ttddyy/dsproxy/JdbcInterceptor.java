package net.ttddyy.dsproxy;

import org.jspecify.annotations.Nullable;

/**
 * Around-interceptor for the calls a proxy makes to the underlying JDBC object.
 *
 * <p>An interceptor can call {@link JdbcInvocation#proceed()} zero, one or more times, return a different value, or
 * translate the exception. It sits around the driver call: listener callbacks, query/parameter transformation,
 * result wrapping and the repeatable-read cache run outside it, so listeners see what the interceptor did (a faked
 * value, a translated exception, one {@code beforeQuery}/{@code afterQuery} for a retry loop).
 *
 * <p>Only calls that reach the driver are intercepted, once per application call. Not intercepted: {@code toString},
 * {@code equals}, {@code hashCode}, {@code unwrap}, {@code isWrapperFor}, the {@link ProxyJdbcObject} methods,
 * {@code Statement#getConnection()}, cached {@code getGeneratedKeys()}, repeatable-read replays and the proxy's own
 * helper calls.
 *
 * <p>Interceptors nest like servlet filters: the first registered is the outermost. Code before {@code proceed()} runs
 * in registration order, code after it in reverse.
 *
 * <p>Arguments are read-only: {@link JdbcInvocation#getArgs()} returns a copy. Rewrite queries and parameters with
 * {@link net.ttddyy.dsproxy.transform.QueryTransformer} / {@link net.ttddyy.dsproxy.transform.ParameterTransformer},
 * which listeners see.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
@FunctionalInterface
public interface JdbcInterceptor {

    /**
     * Intercept one driver call.
     *
     * @param invocation the call; {@link JdbcInvocation#proceed()} continues the chain
     * @return the value to return; must be assignable to the method's return type, not {@code null} for a primitive
     *         return type or for a JDBC object the driver never returns as {@code null}
     * @throws Throwable what the driver or the interceptor threw
     */
    @Nullable Object intercept(JdbcInvocation invocation) throws Throwable;

}
