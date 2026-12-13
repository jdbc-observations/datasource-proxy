package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.listener.ResultRowContext;
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Test for {@code ProxyDataSourceListener#eachResultRow}.
 */
class EachResultRowTest {

    private static final String SELECT = "select * from emp order by id";

    private DataSource jdbcDataSource;
    private final List<ResultRowContext> contexts = new ArrayList<>();
    private final ProxyDataSourceListener recorder = new ProxyDataSourceListener() {
        @Override
        public void eachResultRow(ResultRowContext context) {
            contexts.add(context);
        }
    };

    @BeforeEach
    void setUp() throws Exception {
        this.jdbcDataSource = TestUtils.getDataSourceWithData();
    }

    @AfterEach
    void tearDown() throws Exception {
        TestUtils.shutdown(this.jdbcDataSource);
    }

    private ProxyDataSourceBuilder builder() {
        return ProxyDataSourceBuilder.create(this.jdbcDataSource).name("myDs");
    }

    private static void readAll(DataSource ds, String sql) throws Exception {
        try (Connection c = ds.getConnection(); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            while (rs.next()) {
            }
        }
    }

    @Test
    void rowNumbersAreOneBasedAndStopAtEnd() throws Exception {
        readAll(builder().proxyResultSet().listener(this.recorder).build(), SELECT);
        assertThat(this.contexts).extracting(ResultRowContext::getRowNumber).containsExactly(1, 2);
        for (ResultRowContext ctx : this.contexts) {
            assertThat(ctx.getQueries()).extracting(QueryInfo::getQuery).containsExactly(SELECT);
            assertThat(ctx.isGeneratedKeys()).isFalse();
            assertThat(ctx.getDataSourceName()).isEqualTo("myDs");
            assertThat(ctx.getConnectionId()).isNotNull();
        }
    }

    @Test
    void emptyResultFiresNothing() throws Exception {
        readAll(builder().proxyResultSet().listener(this.recorder).build(), "select * from emp where id = -1");
        assertThat(this.contexts).isEmpty();
    }

    @Test
    void contextProxyResultSetIsTheProxy() throws Exception {
        DataSource ds = builder().proxyResultSet().listener(this.recorder).build();
        try (Connection c = ds.getConnection(); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(SELECT)) {
            rs.next();
            assertThat(this.contexts.get(0).getProxyResultSet()).isSameAs(rs);
        }
    }

    @Test
    void firesAfterAfterMethodForNext() throws Exception {
        List<String> calls = new ArrayList<>();
        ProxyDataSourceListener l = new ProxyDataSourceListener() {
            @Override
            public void afterMethod(MethodExecutionContext context) {
                if (context.getMethod().getName().equals("next")) {
                    calls.add("afterMethod:next");
                }
            }

            @Override
            public void eachResultRow(ResultRowContext context) {
                calls.add("row:" + context.getRowNumber());
            }
        };
        readAll(builder().proxyResultSet().listener(l).build(), SELECT);
        assertThat(calls).containsExactly("afterMethod:next", "row:1", "afterMethod:next", "row:2", "afterMethod:next");
    }

    @Test
    void eachResultRowExceptionPropagatesFromNext() throws Exception {
        List<String> calls = new ArrayList<>();
        ProxyDataSourceListener l = new ProxyDataSourceListener() {
            @Override
            public void afterMethod(MethodExecutionContext context) {
                calls.add("afterMethod:" + context.getMethod().getName());
            }

            @Override
            public void eachResultRow(ResultRowContext context) {
                throw new IllegalStateException("boom");
            }
        };
        DataSource ds = builder().proxyResultSet().listener(l).build();
        try (Connection c = ds.getConnection(); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(SELECT)) {
            calls.clear();
            assertThatThrownBy(rs::next).isInstanceOf(IllegalStateException.class).hasMessage("boom");
            assertThat(calls).containsExactly("afterMethod:next");
        }
    }

    @Test
    void noRowCallbackWithoutProxyResultSet() throws Exception {
        readAll(builder().listener(this.recorder).build(), SELECT);
        assertThat(this.contexts).isEmpty();
    }

    @Test
    void replayDoesNotFireEachResultRow() throws Exception {
        DataSource ds = builder().repeatableReadResultSet().listener(this.recorder).build();
        try (Connection c = ds.getConnection(); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(SELECT)) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.next()).isTrue();
            rs.beforeFirst();
            while (rs.next()) {
            }
            rs.beforeFirst();
            while (rs.next()) {
            }
        }
        assertThat(this.contexts).extracting(ResultRowContext::getRowNumber).containsExactly(1, 2);
    }

    @Test
    void generatedKeysRowsAreMarked() throws Exception {
        DataSource ds = builder().proxyGeneratedKeys().listener(this.recorder).build();
        try (Connection c = ds.getConnection();
             Statement s = c.createStatement()) {
            s.executeUpdate("insert into emp_with_auto_id (name) values ('x')", Statement.RETURN_GENERATED_KEYS);
            try (ResultSet keys = s.getGeneratedKeys()) {
                while (keys.next()) {
                }
            }
        }
        assertThat(this.contexts).hasSize(1);
        assertThat(this.contexts.get(0).isGeneratedKeys()).isTrue();
    }

    @Test
    void builderLambdaShortcut() throws Exception {
        List<Integer> rows = new ArrayList<>();
        readAll(builder().proxyResultSet().eachResultRow(ctx -> rows.add(ctx.getRowNumber())).build(), SELECT);
        assertThat(rows).containsExactly(1, 2);
    }
}
