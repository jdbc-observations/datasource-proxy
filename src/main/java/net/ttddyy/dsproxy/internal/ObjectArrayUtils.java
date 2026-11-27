package net.ttddyy.dsproxy.internal;

/**
 * @author Tadaya Tsuyukubo
 */
public final class ObjectArrayUtils {

    private ObjectArrayUtils() {
    }

    public static boolean isFirstArgString(Object[] args) {
        return args != null && args.length >= 1 && args[0] instanceof String;
    }

}
