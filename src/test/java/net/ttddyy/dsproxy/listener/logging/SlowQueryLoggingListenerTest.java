package net.ttddyy.dsproxy.listener.logging;

import net.ttddyy.dsproxy.TestUtils;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import net.ttddyy.dsproxy.support.ProxyDataSource;
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class SlowQueryLoggingListenerTest {

    private DataSource jdbcDataSource;
    private SlowQueryLoggingListener listener;

    @AfterEach
    void teardown() throws Exception {
        if (this.listener != null) {
            this.listener.getExecutor().shutdownNow();
        }
        if (this.jdbcDataSource != null) {
            TestUtils.shutdown(this.jdbcDataSource);
        }
    }

    private Connection connect(ProxyDataSourceBuilder builder) throws Exception {
        ProxyDataSource pds = builder.build();
        Connection conn = pds.getConnection();
        conn.createStatement().execute("CREATE FUNCTION funcSleep()" +
                " RETURNS INTEGER" +
                " LANGUAGE JAVA DETERMINISTIC NO SQL" +
                " EXTERNAL NAME 'CLASSPATH:net.ttddyy.dsproxy.listener.logging.SlowQueryLoggingListenerTest.funcSleep'");
        return conn;
    }

    @Test
    void logsSlowQueryWithMeasuredTime() throws Exception {
        List<String> out = new CopyOnWriteArrayList<>();
        this.listener = SlowQueryLoggingListener.builder().threshold(Duration.ofMillis(100))
                .sink(out::add, () -> true)
                .formatter(c -> String.valueOf(c.getElapsedTime().toMillis())).build();
        Connection conn = connect(builderFor(this.listener));
        conn.prepareCall("CALL funcSleep()").execute();
        // barrier: the single-thread scheduler has finished any callback queued before this
        this.listener.getExecutor().schedule(() -> { }, 0, TimeUnit.MILLISECONDS).get();

        assertThat(out).hasSize(1);
        assertThat(Long.parseLong(out.get(0))).isGreaterThanOrEqualTo(100);
    }

    private ProxyDataSourceBuilder builderFor(SlowQueryLoggingListener l) throws Exception {
        this.jdbcDataSource = TestUtils.getDataSourceWithData();
        return ProxyDataSourceBuilder.create(this.jdbcDataSource).listener(l);
    }

    @Test
    void fastQueryLogsNothing() throws Exception {
        List<String> out = new CopyOnWriteArrayList<>();
        this.listener = SlowQueryLoggingListener.builder().threshold(Duration.ofMillis(100))
                .sink(out::add, () -> true).build();
        Connection conn = connect(builderFor(this.listener));
        conn.createStatement().execute("SELECT 1 FROM INFORMATION_SCHEMA.SYSTEM_USERS");
        // single-thread scheduler: the check has run by the time this returns
        this.listener.getExecutor().schedule(() -> { }, 150, TimeUnit.MILLISECONDS).get();
        assertThat(out).isEmpty();
    }

    @Test
    void sharedContextNotModified() throws Exception {
        AtomicReference<QueryExecutionContext> formatted = new AtomicReference<>();
        AtomicReference<QueryExecutionContext> shared = new AtomicReference<>();
        AtomicReference<Duration> sharedElapsedWhileFormatting = new AtomicReference<>();
        this.listener = SlowQueryLoggingListener.builder().threshold(Duration.ofMillis(100))
                .sink(m -> { }, () -> true)
                .formatter(c -> {
                    formatted.set(c);
                    sharedElapsedWhileFormatting.set(shared.get().getElapsedTime());
                    return "x";
                }).build();
        Connection conn = connect(builderFor(this.listener).beforeQuery(shared::set));
        conn.prepareCall("CALL funcSleep()").execute();
        // barrier: the single-thread scheduler has finished any callback queued before this
        this.listener.getExecutor().schedule(() -> { }, 0, TimeUnit.MILLISECONDS).get();

        assertThat(formatted.get()).isNotNull().isNotSameAs(shared.get());
        assertThat(formatted.get().getElapsedTime()).isGreaterThanOrEqualTo(Duration.ofMillis(100));
        assertThat(sharedElapsedWhileFormatting.get()).isEqualTo(Duration.ZERO);
    }

    @Test
    void disabledTargetNeverCallsFilterOrFormatter() {
        AtomicInteger calls = new AtomicInteger();
        SlowQueryLoggingListener l = SlowQueryLoggingListener.builder().threshold(Duration.ofMillis(100))
                .sink(m -> calls.incrementAndGet(), () -> false)
                .filter(c -> {
                    calls.incrementAndGet();
                    return true;
                }).formatter(c -> {
                    calls.incrementAndGet();
                    return "x";
                }).build();
        try {
            l.onSlowQuery(LogFixtures.prepared(), Duration.ofMillis(200));
            assertThat(calls).hasValue(0);
        } finally {
            l.getExecutor().shutdownNow();
        }
    }

    @Test
    void thresholdRequiredAndPositive() {
        assertThatThrownBy(() -> SlowQueryLoggingListener.builder().build()).isInstanceOf(IllegalStateException.class)
                .hasMessage("threshold is required");
        assertThatThrownBy(() -> SlowQueryLoggingListener.builder().threshold(Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** hsqldb function to sleep 400 msec */
    public static int funcSleep() throws Exception {
        TimeUnit.MILLISECONDS.sleep(400);
        return 0;
    }
}
