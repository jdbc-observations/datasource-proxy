package net.ttddyy.dsproxy.count;

import java.time.Duration;
import java.util.Collection;

/**
 * Immutable snapshot of query metrics.
 *
 * @param select    number of SELECT queries
 * @param insert    number of INSERT queries
 * @param update    number of UPDATE queries
 * @param delete    number of DELETE queries
 * @param other     number of other queries
 * @param statement number of executions through {@link java.sql.Statement}
 * @param prepared  number of executions through {@link java.sql.PreparedStatement}
 * @param callable  number of executions through {@link java.sql.CallableStatement}
 * @param total     number of executions (a batch counts once)
 * @param success   number of successful executions
 * @param failure   number of failed executions
 * @param time      total execution time
 * @author Tadaya Tsuyukubo
 * @see QueryCounter
 * @see DataSourceQueryCounter
 */
public record QueryCount(long select, long insert, long update, long delete, long other,
                         long statement, long prepared, long callable,
                         long total, long success, long failure, Duration time) {

    static final QueryCount ZERO = new QueryCount(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, Duration.ZERO);

    static QueryCount sum(Collection<QueryCount> counts) {
        long select = 0, insert = 0, update = 0, delete = 0, other = 0, statement = 0, prepared = 0, callable = 0;
        long total = 0, success = 0, failure = 0, timeNanos = 0;
        for (QueryCount c : counts) {
            select += c.select;
            insert += c.insert;
            update += c.update;
            delete += c.delete;
            other += c.other;
            statement += c.statement;
            prepared += c.prepared;
            callable += c.callable;
            total += c.total;
            success += c.success;
            failure += c.failure;
            timeNanos += c.time.toNanos();
        }
        return new QueryCount(select, insert, update, delete, other, statement, prepared, callable, total, success,
                failure, Duration.ofNanos(timeNanos));
    }

}
