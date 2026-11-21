package net.ttddyy.dsproxy.listener.logging;

import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import org.junit.jupiter.api.Test;

import java.lang.System.Logger.Level;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

class QueryLoggingListenerTest {

    private final QueryExecutionContext ctx = LogFixtures.prepared();

    @Test
    void logsToSystemLoggerAtLevel() {
        var logger = new RecordingSystemLogger("q", Level.DEBUG);
        QueryLoggingListener.builder().logger(logger, Level.DEBUG).build().afterQuery(this.ctx);
        assertThat(logger.messages).containsExactly("DEBUG " + QueryLogFormatter.defaults().format(this.ctx));
    }

    @Test
    void disabledTargetFormatsNothing() {
        AtomicInteger formatted = new AtomicInteger();
        AtomicInteger filtered = new AtomicInteger();
        Function<QueryExecutionContext, String> f = c -> {
            formatted.incrementAndGet();
            return "x";
        };
        Predicate<QueryExecutionContext> p = c -> {
            filtered.incrementAndGet();
            return true;
        };
        QueryLoggingListener.builder().logger(new RecordingSystemLogger("q", Level.INFO), Level.DEBUG)
                .formatter(f).filter(p).build().afterQuery(this.ctx);
        QueryLoggingListener.builder().sink(m -> fail("sink called"), () -> false)
                .formatter(f).filter(p).build().afterQuery(this.ctx);
        assertThat(formatted).hasValue(0);
        assertThat(filtered).hasValue(0);
    }

    @Test
    void filterSkipsQuery() {
        List<String> out = new ArrayList<>();
        QueryLoggingListener.builder().sink(out::add, () -> true).filter(c -> false).build().afterQuery(this.ctx);
        assertThat(out).isEmpty();
        QueryLoggingListener.builder().sink(out::add, () -> true).filter(c -> true).build().afterQuery(this.ctx);
        assertThat(out).hasSize(1);
    }

    @Test
    void customFormatterFunction() {
        List<String> out = new ArrayList<>();
        QueryLoggingListener.builder().sink(out::add, () -> true)
                .formatter(c -> "custom:" + c.getDataSourceName()).build().afterQuery(this.ctx);
        assertThat(out).containsExactly("custom:" + this.ctx.getDataSourceName());
    }

    @Test
    void beforeQueryLogsNothing() {
        List<String> out = new ArrayList<>();
        QueryLoggingListener.builder().sink(out::add, () -> true).build().beforeQuery(this.ctx);
        assertThat(out).isEmpty();
    }

    @Test
    void lastTargetWins() {
        List<String> out = new ArrayList<>();
        var logger = new RecordingSystemLogger("q", Level.DEBUG);
        QueryLoggingListener.builder().logger(logger, Level.DEBUG).sink(out::add, () -> true).build().afterQuery(this.ctx);
        assertThat(logger.messages).isEmpty();
        assertThat(out).hasSize(1);
    }

    @Test
    void defaultFormatterIsDefaults() {
        var l = QueryLoggingListener.builder().build();
        assertThat(l.getFormatter().apply(this.ctx)).isEqualTo(QueryLogFormatter.defaults().format(this.ctx));
        assertThat(l.getFilter().test(this.ctx)).isTrue();
    }
}
