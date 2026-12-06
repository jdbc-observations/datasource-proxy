package net.ttddyy.dsproxy.internal;

import org.jspecify.annotations.Nullable;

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
}
