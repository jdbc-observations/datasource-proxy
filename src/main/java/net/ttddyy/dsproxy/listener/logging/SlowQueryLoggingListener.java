package net.ttddyy.dsproxy.listener.logging;

import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import net.ttddyy.dsproxy.listener.SlowQueryListener;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Logs queries that are still running after a threshold. The formatted context reports the elapsed time at the check;
 * the shared context is not modified.
 */
public final class SlowQueryLoggingListener extends SlowQueryListener {

    private final LogTarget target;
    private final Function<QueryExecutionContext, String> formatter;
    private final Predicate<QueryExecutionContext> filter;

    private SlowQueryLoggingListener(Builder builder, Duration threshold) {
        this.target = builder.target;
        this.formatter = builder.formatter;
        this.filter = builder.filter;
        setThreshold(threshold);
    }

    public static Builder builder() {
        return new Builder();
    }

    @Override
    protected void onSlowQuery(QueryExecutionContext queryExecutionContext, Duration elapsedTime) {
        if (this.target.enabled().getAsBoolean()) {
            QueryExecutionContext ctx = new ElapsedTimeContext(queryExecutionContext, elapsedTime);
            if (this.filter.test(ctx)) {
                this.target.sink().accept(this.formatter.apply(ctx));
            }
        }
    }

    public Function<QueryExecutionContext, String> getFormatter() {
        return this.formatter;
    }

    public Predicate<QueryExecutionContext> getFilter() {
        return this.filter;
    }

    /**
     * Builder. Defaults: logger named {@code SlowQueryLoggingListener.class.getName()} at {@code WARN},
     * {@link QueryLogFormatter#defaults()}, no filtering. The last target call wins. The threshold is required.
     */
    public static final class Builder {

        private LogTarget target = LogTarget.logger(System.getLogger(SlowQueryLoggingListener.class.getName()),
                System.Logger.Level.WARNING);
        private Function<QueryExecutionContext, String> formatter = QueryLogFormatter.defaults();
        private Predicate<QueryExecutionContext> filter = c -> true;
        private @Nullable Duration threshold;

        private Builder() {
        }

        /**
         * @param threshold positive, non-null duration
         * @throws IllegalArgumentException if null, zero or negative
         */
        public Builder threshold(Duration threshold) {
            if (threshold == null || threshold.isZero() || threshold.isNegative()) {
                throw new IllegalArgumentException("threshold must be positive: " + threshold);
            }
            this.threshold = threshold;
            return this;
        }

        public Builder logger(System.Logger logger, System.Logger.Level level) {
            this.target = LogTarget.logger(Objects.requireNonNull(logger, "logger"), Objects.requireNonNull(level, "level"));
            return this;
        }

        /**
         * Logs to a custom sink.
         *
         * @param sink    receives each formatted entry
         * @param enabled checked before filtering and formatting; give a real check so disabled logging formats nothing
         */
        public Builder sink(Consumer<String> sink, BooleanSupplier enabled) {
            this.target = LogTarget.sink(Objects.requireNonNull(sink, "sink"), Objects.requireNonNull(enabled, "enabled"));
            return this;
        }

        public Builder systemOut() {
            this.target = LogTarget.systemOut();
            return this;
        }

        public Builder formatter(Function<QueryExecutionContext, String> formatter) {
            this.formatter = Objects.requireNonNull(formatter, "formatter");
            return this;
        }

        public Builder filter(Predicate<QueryExecutionContext> filter) {
            this.filter = Objects.requireNonNull(filter, "filter");
            return this;
        }

        public SlowQueryLoggingListener build() {
            if (this.threshold == null) {
                throw new IllegalStateException("threshold is required");
            }
            return new SlowQueryLoggingListener(this, this.threshold);
        }
    }
}
