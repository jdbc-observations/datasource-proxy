package net.ttddyy.dsproxy.listener;

import static net.ttddyy.dsproxy.QueryExecutionContextBuilder.withQueries;
import net.ttddyy.dsproxy.proxy.MutableQueryExecutionContext;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.TestUtils;
import net.ttddyy.dsproxy.support.ProxyDataSource;
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;

/**
 * @author Tadaya Tsuyukubo
 */
public class SlowQueryListenerTest {

    private DataSource jdbcDataSource;
    private SlowQueryListener slowListener;

    @AfterEach
    void teardown() throws Exception {
        if (this.slowListener != null) {
            this.slowListener.getExecutor().shutdownNow();
        }
        if (this.jdbcDataSource != null) {
            TestUtils.shutdown(this.jdbcDataSource);
        }
    }


    @Test
    void onSlowQuery() throws Exception {

        final MutableQueryExecutionContext executionInfo = new MutableQueryExecutionContext();
        final List<QueryInfo> queryInfo = new ArrayList<QueryInfo>();

        final AtomicInteger counter = new AtomicInteger();
        final AtomicReference<Duration> elapsedHolder = new AtomicReference<>();
        final AtomicReference<QueryExecutionContext> contextHolder = new AtomicReference<>();

        // the callback runs on the executor thread: capture, then assert on the test thread
        SlowQueryListener listener = new SlowQueryListener() {
            @Override
            protected void onSlowQuery(QueryExecutionContext execInfo, Duration elapsedTime) {
                counter.incrementAndGet();
                elapsedHolder.set(elapsedTime);
                contextHolder.set(execInfo);
            }
        };
        listener.setThreshold(Duration.ofMillis(50));

        // simulate slow query
        listener.beforeQuery(withQueries(executionInfo, queryInfo));
        TimeUnit.MILLISECONDS.sleep(200);  // ample time
        listener.afterQuery(withQueries(executionInfo, queryInfo));

        assertThat(counter.get()).as("callback should be called, and it should be once").isOne();
        assertThat(elapsedHolder.get()).isGreaterThanOrEqualTo(Duration.ofMillis(50));
        assertThat(contextHolder.get()).isSameAs(executionInfo);
        assertThat(contextHolder.get().getQueries()).isSameAs(queryInfo);
    }

    @Test
    void beforeQueryWithoutThresholdFails() {
        SlowQueryListener listener = new SlowQueryListener();
        assertThatThrownBy(() -> listener.beforeQuery(new MutableQueryExecutionContext()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("threshold is not set");
    }

    @Test
    void thresholdMustBePositive() {
        SlowQueryListener listener = new SlowQueryListener();
        assertThatThrownBy(() -> listener.setThreshold(Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> listener.setThreshold(Duration.ofMillis(-1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> listener.setThreshold(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onSlowQueryWithFastQuery() throws Exception {

        SlowQueryListener listener = new SlowQueryListener() {
            @Override
            protected void onSlowQuery(QueryExecutionContext execInfo, Duration elapsedTime) {
                fail("onSlowQuery method should not be called for fast query");
            }
        };
        listener.setThreshold(Duration.ofMillis(100));

        final MutableQueryExecutionContext executionInfo = new MutableQueryExecutionContext();
        final List<QueryInfo> queryInfo = new ArrayList<QueryInfo>();

        // calling immediately after
        listener.beforeQuery(withQueries(executionInfo, queryInfo));
        listener.afterQuery(withQueries(executionInfo, queryInfo));
    }


    @Test
    void contextElapsedTimeIsZeroInCallback() throws Exception {
        final AtomicReference<Duration> contextElapsed = new AtomicReference<>();
        final AtomicReference<Duration> argElapsed = new AtomicReference<>();
        SlowQueryListener listener = new SlowQueryListener() {
            @Override
            protected void onSlowQuery(QueryExecutionContext ctx, Duration elapsedTime) {
                contextElapsed.set(ctx.getElapsedTime());
                argElapsed.set(elapsedTime);
            }
        };
        listener.setThreshold(Duration.ofMillis(100));
        this.slowListener = listener;

        this.jdbcDataSource = TestUtils.getDataSourceWithData();
        ProxyDataSource pds = ProxyDataSourceBuilder.create(jdbcDataSource).listener(listener).build();

        String funcSleep = "CREATE FUNCTION funcSleep()" +
                " RETURNS INTEGER" +
                " LANGUAGE JAVA DETERMINISTIC NO SQL" +
                " EXTERNAL NAME 'CLASSPATH:net.ttddyy.dsproxy.listener.SlowQueryListenerTest.funcSleep'";

        Connection conn = pds.getConnection();
        conn.createStatement().execute(funcSleep);
        conn.prepareCall("CALL funcSleep()").execute();
        // barrier: the single-thread scheduler has finished any callback queued before this
        listener.getExecutor().schedule(() -> { }, 0, TimeUnit.MILLISECONDS).get();

        assertThat(contextElapsed.get()).isZero();
        assertThat(argElapsed.get()).isGreaterThanOrEqualTo(Duration.ofMillis(100));
    }


    /**
     * hsqldb function to sleep 400 msec
     */
    public static int funcSleep() throws Exception {
        TimeUnit.MILLISECONDS.sleep(400);
        return 0;
    }


}
