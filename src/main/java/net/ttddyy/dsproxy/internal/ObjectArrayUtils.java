package net.ttddyy.dsproxy.internal;

import org.jspecify.annotations.Nullable;

/**
 * @author Tadaya Tsuyukubo
 */
public final class ObjectArrayUtils {

    private ObjectArrayUtils() {
    }

    public static boolean isFirstArgString(@Nullable Object @Nullable [] args) {
        return args != null && args.length >= 1 && args[0] instanceof String;
    }

}
