package net.ttddyy.dsproxy.listener.logging;

import net.ttddyy.dsproxy.QueryExecutionContextBuilder;
import net.ttddyy.dsproxy.QueryInfoBuilder;
import net.ttddyy.dsproxy.StatementType;
import net.ttddyy.dsproxy.internal.MutableQueryExecutionContext;

import java.time.Duration;
import java.util.List;

/**
 * Shared fixtures for logging tests.
 */
public final class LogFixtures {

    private LogFixtures() {
    }

    /**
     * Data source {@code ds}, connection {@code 1}, 3 ms, success, {@code PREPARED}, not batch, one query with
     * parameters {@code (1 to 42, 2 to "foo")}.
     */
    public static MutableQueryExecutionContext prepared() {
        MutableQueryExecutionContext ctx = QueryExecutionContextBuilder.create()
                .dataSourceName("ds").connectionId("1").elapsedTime(Duration.ofMillis(3)).success(true)
                .statementType(StatementType.PREPARED).batch(false).batchSize(0).build();
        return QueryExecutionContextBuilder.withQueries(ctx, List.of(QueryInfoBuilder.create()
                .query("SELECT * FROM emp WHERE id = ? AND name = ?").param(1, 42).param(2, "foo").build()));
    }
}
