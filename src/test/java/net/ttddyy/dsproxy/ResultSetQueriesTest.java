package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.listener.ResultRowContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Queries and the generated-keys flag reach the ResultSet proxy (observed through {@code eachResultRow}).
 */
class ResultSetQueriesTest {

    private static final String INSERT = "insert into emp_with_auto_id (name) values ('x')";

    record Call(List<QueryInfo> queries, boolean generatedKeys) {
        List<String> queryStrings() {
            return queries.stream().map(QueryInfo::getQuery).toList();
        }
    }

    private final List<Call> calls = new ArrayList<>();
    private final ProxyDataSourceListener recorder = new ProxyDataSourceListener() {
        @Override
        public void eachResultRow(ResultRowContext context) {
            calls.add(new Call(context.getQueries(), context.isGeneratedKeys()));
        }
    };
    private DataSource ds;
    private DataSource actual;

    @BeforeEach
    void setUp() throws Exception {
        this.actual = TestUtils.getDataSourceWithData();
    }

    @AfterEach
    void tearDown() throws Exception {
        TestUtils.shutdown(this.actual);
    }

    private ProxyDataSourceBuilder builder() {
        return ProxyDataSourceBuilder.create(this.actual).proxyResultSet().proxyGeneratedKeys().listener(this.recorder);
    }

    private Call last() {
        return this.calls.get(this.calls.size() - 1);
    }

    @Test
    void executeQueryPassesItsQuery() throws Exception {
        this.ds = builder().build();
        try (Connection c = this.ds.getConnection(); Statement s = c.createStatement()) {
            s.executeQuery("select * from emp").next();
        }
        assertThat(last().queryStrings()).containsExactly("select * from emp");
        assertThat(last().generatedKeys()).isFalse();
    }

    @Test
    void getResultSetAfterExecutePassesQuery() throws Exception {
        this.ds = builder().build();
        try (Connection c = this.ds.getConnection(); Statement s = c.createStatement()) {
            s.execute("select * from emp");
            s.getResultSet().next();
        }
        assertThat(last().queryStrings()).containsExactly("select * from emp");
        assertThat(last().generatedKeys()).isFalse();
    }

    @Test
    void preparedGetResultSetAfterExecutePassesQuery() throws Exception {
        this.ds = builder().build();
        try (Connection c = this.ds.getConnection(); PreparedStatement ps = c.prepareStatement("select * from emp where id = ?")) {
            ps.setInt(1, 1);
            ps.execute();
            ps.getResultSet().next();
        }
        assertThat(last().queryStrings()).containsExactly("select * from emp where id = ?");
        assertThat(last().generatedKeys()).isFalse();
    }

    @Test
    void getResultSetUsesLatestExecution() throws Exception {
        this.ds = builder().build();
        try (Connection c = this.ds.getConnection(); Statement s = c.createStatement()) {
            s.execute("select id from emp");
            s.execute("select name from emp");
            s.getResultSet().next();
        }
        assertThat(last().queryStrings()).containsExactly("select name from emp");
    }

    @Test
    void getGeneratedKeysPassesInsertAndFlag() throws Exception {
        this.ds = builder().build();
        try (Connection c = this.ds.getConnection();
             PreparedStatement ps = c.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.executeUpdate();
            ps.getGeneratedKeys().next();
        }
        assertThat(last().queryStrings()).containsExactly(INSERT);
        assertThat(last().generatedKeys()).isTrue();
    }

    @Test
    void autoRetrievedGeneratedKeysPassInsertAndFlag() throws Exception {
        this.ds = builder().autoRetrieveGeneratedKeys(false).build();
        try (Connection c = this.ds.getConnection();
             PreparedStatement ps = c.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.executeUpdate();
            ps.getGeneratedKeys().next();  // served from the auto-retrieved cache
            assertThat(this.calls).hasSize(1);
        }
        assertThat(last().queryStrings()).containsExactly(INSERT);
        assertThat(last().generatedKeys()).isTrue();
    }

    @Test
    void queriesListIsUnmodifiable() throws Exception {
        this.ds = builder().build();
        try (Connection c = this.ds.getConnection(); Statement s = c.createStatement()) {
            s.executeQuery("select * from emp").next();
        }
        List<QueryInfo> queries = last().queries();
        assertThatThrownBy(() -> queries.add(new QueryInfo("x"))).isInstanceOf(UnsupportedOperationException.class);
    }
}
