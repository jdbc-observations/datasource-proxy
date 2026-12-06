package net.ttddyy.dsproxy.listener.logging;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Where a log entry goes, and whether it is currently wanted.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
record LogTarget(BooleanSupplier enabled, Consumer<String> sink) {

    static LogTarget logger(System.Logger logger, System.Logger.Level level) {
        return new LogTarget(() -> logger.isLoggable(level), msg -> logger.log(level, msg));
    }

    static LogTarget sink(Consumer<String> sink, BooleanSupplier enabled) {
        return new LogTarget(enabled, sink);
    }

    static LogTarget systemOut() {
        return new LogTarget(() -> true, System.out::println);
    }
}
