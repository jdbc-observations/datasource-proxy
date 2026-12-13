package net.ttddyy.dsproxy.count;

import net.ttddyy.dsproxy.QueryInfo;

import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import net.ttddyy.dsproxy.count.QueryTypeDetector;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Records query counts. Added by {@code ProxyDataSourceBuilder.countQuery()}.
 *
 * @author Tadaya Tsuyukubo
 * @see DataSourceQueryCounter
 * @since 2.0.0
 */
public final class QueryCountListener implements ProxyDataSourceListener {

    private final @Nullable DataSourceQueryCounter counter;

    private final QueryTypeDetector queryTypeDetector;

    public QueryCountListener(@Nullable DataSourceQueryCounter counter, QueryTypeDetector queryTypeDetector) {
        this.counter = counter;
        this.queryTypeDetector = queryTypeDetector;
    }

    @Override
    public void afterQuery(QueryExecutionContext context) {
        QueryCounter.Scope scope = QueryCounter.current();
        if (scope == null && this.counter == null) {
            return;
        }
        List<QueryType> types = new ArrayList<>(context.getQueries().size());
        for (QueryInfo queryInfo : context.getQueries()) {
            // no SQL in the message: it may carry sensitive literals
            types.add(Objects.requireNonNull(this.queryTypeDetector.detect(queryInfo.getQuery()),
                    () -> "QueryTypeDetector " + this.queryTypeDetector.getClass().getName() + " returned null"));
        }
        String name = context.getDataSourceName();
        for (QueryCounter.Scope s = scope; s != null; s = s.parent()) {
            s.record(name, context, types);
        }
        if (this.counter != null) {
            this.counter.record(name, context, types);
        }
    }

    public @Nullable DataSourceQueryCounter getCounter() {
        return this.counter;
    }

    public QueryTypeDetector getQueryTypeDetector() {
        return this.queryTypeDetector;
    }

}
