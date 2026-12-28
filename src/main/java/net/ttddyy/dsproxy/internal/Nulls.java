package net.ttddyy.dsproxy.internal;

import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;

/**
 * Nullness helpers for values the checker cannot prove non-null.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
public final class Nulls {

    private Nulls() {
    }

    /**
     * Tell NullAway a value is non-null without a runtime check, so behavior is unchanged
     * (registered as NullAway's {@code CastToNonNullMethod}).
     *
     * @param value value known to be non-null by contract (e.g. JDBC API), but not provably so
     * @param <T>   value type
     * @return the same value
     */
    @SuppressWarnings("NullAway")
    public static <T> T castToNonNull(@Nullable T value) {
        return value;
    }

    /**
     * Reject a {@code null} result of a JDBC call that never returns {@code null}; one can only come from a
     * {@link net.ttddyy.dsproxy.JdbcInterceptor} short-circuiting the call.
     *
     * @param value  the call's result
     * @param method the called method
     * @param <T>    value type
     * @return the same value
     * @throws NullPointerException naming the method when {@code value} is {@code null}
     * @since 2.0.0
     */
    public static <T> T requireNonNullResult(@Nullable T value, Method method) {
        if (value == null) {
            throw new NullPointerException(method.getDeclaringClass().getSimpleName() + "." + method.getName()
                    + " returned null; an interceptor must not return null for it");
        }
        return value;
    }
}
