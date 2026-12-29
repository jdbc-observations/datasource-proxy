package net.ttddyy.dsproxy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Per-query choice of the ResultSet proxy with {@link ResultSetProxyModeSelector}.
 */
class ResultSetProxyModeSelectorTest {

    private static final String INSERT = "insert into emp_with_auto_id (name) values ('x')";

    private final List<String> selections = new ArrayList<>();
    private DataSource hsql;

    @BeforeEach
    void setUp() throws Exception {
        this.hsql = TestUtils.getDataSourceWithData();
    }

    @AfterEach
    void tearDown() throws Exception {
        TestUtils.shutdown(this.hsql);
    }

    private ResultSetProxyMode recordAndRepeat(List<QueryInfo> queries, boolean generatedKeys) {
        this.selections.add(queries.stream().map(QueryInfo::getQuery).toList() + " " + generatedKeys);
        return ResultSetProxyMode.REPEATABLE_READ;
    }

    private static void assertRereadable(ResultSet rs) throws SQLException {
        assertThat(rs.next()).isTrue();
        Object first = rs.getObject(1);
        rs.beforeFirst();
        assertThat(rs.next()).isTrue();
        assertThat(rs.getObject(1)).isEqualTo(first);
    }

    @Test
    void selectsByQuery() throws Exception {
        DataSource ds = ProxyDataSourceBuilder.create(this.hsql)
                .proxyResultSet((queries, generatedKeys) -> queries.get(0).getQuery().contains("name")
                        ? ResultSetProxyMode.REPEATABLE_READ : ResultSetProxyMode.SIMPLE)
                .build();

        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            assertRereadable(stmt.executeQuery("select name from emp"));

            // same statement, next query: forward-only
            ResultSet simple = stmt.executeQuery("select id from emp");
            simple.next();
            assertThatThrownBy(simple::beforeFirst).isInstanceOf(SQLException.class);

            stmt.execute("select name from emp");
            assertRereadable(stmt.getResultSet());
        }
    }

    @Test
    void selectsForGeneratedKeys() throws Exception {
        DataSource ds = ProxyDataSourceBuilder.create(this.hsql).proxyGeneratedKeys(this::recordAndRepeat).build();

        try (Connection conn = ds.getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.executeUpdate();
            assertRereadable(ps.getGeneratedKeys());
        }
        assertThat(this.selections).containsExactly("[" + INSERT + "] true");
    }

    @Test
    void selectsOnceForAutoRetrievedGeneratedKeys() throws Exception {
        DataSource ds = ProxyDataSourceBuilder.create(this.hsql)
                .proxyGeneratedKeys(this::recordAndRepeat).autoRetrieveGeneratedKeys(false).build();

        try (Connection conn = ds.getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.executeUpdate();
            assertRereadable(ps.getGeneratedKeys());
        }
        assertThat(this.selections).containsExactly("[" + INSERT + "] true");
    }

    @Test
    void queriesAreEmptyBeforeAnyExecution() throws Exception {
        DataSource ds = ProxyDataSourceBuilder.create(this.hsql).proxyGeneratedKeys(this::recordAndRepeat).build();

        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.getGeneratedKeys();
        }
        assertThat(this.selections).containsExactly("[] true");
    }

    @Test
    void nullModeFailsClearly() throws Exception {
        DataSource ds = ProxyDataSourceBuilder.create(this.hsql).proxyResultSet((queries, generatedKeys) -> null).build();

        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            assertThatThrownBy(() -> stmt.executeQuery("select name from emp"))
                    .isInstanceOf(NullPointerException.class)
                    .hasMessage("ResultSetProxyModeSelector returned null");
        }
    }

}
