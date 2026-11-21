package net.ttddyy.dsproxy.listener.logging;

import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Logs each query after it has executed. Immutable and thread-safe once built.
 *
 * <p>Nothing is filtered or formatted when the target is disabled.
 */
public final class QueryLoggingListener implements ProxyDataSourceListener {

    private final LogTarget target;
    private final Function<QueryExecutionContext, String> formatter;
    private final Predicate<QueryExecutionContext> filter;

    private QueryLoggingListener(Builder builder) {
        this.target = builder.target;
        this.formatter = builder.formatter;
        this.filter = builder.filter;
    }

    public static Builder builder() {
        return new Builder();
    }

    @Override
    public void afterQuery(QueryExecutionContext context) {
        if (this.target.enabled().getAsBoolean() && this.filter.test(context)) {
            this.target.sink().accept(this.formatter.apply(context));
        }
    }

    public Function<QueryExecutionContext, String> getFormatter() {
        return this.formatter;
    }

    public Predicate<QueryExecutionContext> getFilter() {
        return this.filter;
    }

    /**
     * Builder. Defaults: logger named {@code QueryLoggingListener.class.getName()} at {@code DEBUG},
     * {@link QueryLogFormatter#defaults()}, no filtering. The last target call wins.
     */
    public static final class Builder {

        private LogTarget target = LogTarget.logger(System.getLogger(QueryLoggingListener.class.getName()),
                System.Logger.Level.DEBUG);
        private Function<QueryExecutionContext, String> formatter = QueryLogFormatter.defaults();
        private Predicate<QueryExecutionContext> filter = c -> true;

        private Builder() {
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

        public QueryLoggingListener build() {
            return new QueryLoggingListener(this);
        }
    }
}
