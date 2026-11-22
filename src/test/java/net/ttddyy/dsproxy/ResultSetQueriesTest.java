package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.proxy.ResultSetProxyLogic;
import net.ttddyy.dsproxy.proxy.ResultSetProxyLogicFactory;
import net.ttddyy.dsproxy.support.ProxyDataSource;
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Queries and the generated-keys flag reach {@link ResultSetProxyLogicFactory}.
 */
class ResultSetQueriesTest {

    private static final String INSERT = "insert into emp_with_auto_id (name) values ('x')";

    record Call(List<QueryInfo> queries, boolean generatedKeys) {
        List<String> queryStrings() {
            return queries.stream().map(QueryInfo::getQuery).toList();
        }
    }

    static class RecordingFactory implements ResultSetProxyLogicFactory {
        final List<Call> calls = new ArrayList<>();

        @Override
        public ResultSetProxyLogic create(ResultSet resultSet, List<QueryInfo> queries, boolean generatedKeys,
                                          ConnectionInfo connectionInfo, ProxyConfig proxyConfig) {
            this.calls.add(new Call(queries, generatedKeys));
            return DEFAULT.create(resultSet, queries, generatedKeys, connectionInfo, proxyConfig);
        }

        Call last() {
            return this.calls.get(this.calls.size() - 1);
        }
    }

    private final RecordingFactory factory = new RecordingFactory();
    private ProxyDataSource ds;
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
        return ProxyDataSourceBuilder.create(this.actual).proxyResultSet(this.factory).proxyGeneratedKeys(this.factory);
    }

    @Test
    void executeQueryPassesItsQuery() throws Exception {
        this.ds = builder().build();
        try (Connection c = this.ds.getConnection(); Statement s = c.createStatement()) {
            s.executeQuery("select * from emp");
        }
        assertThat(this.factory.last().queryStrings()).containsExactly("select * from emp");
        assertThat(this.factory.last().generatedKeys()).isFalse();
    }

    @Test
    void getResultSetAfterExecutePassesQuery() throws Exception {
        this.ds = builder().build();
        try (Connection c = this.ds.getConnection(); Statement s = c.createStatement()) {
            s.execute("select * from emp");
            s.getResultSet();
        }
        assertThat(this.factory.last().queryStrings()).containsExactly("select * from emp");
        assertThat(this.factory.last().generatedKeys()).isFalse();
    }

    @Test
    void preparedGetResultSetAfterExecutePassesQuery() throws Exception {
        this.ds = builder().build();
        try (Connection c = this.ds.getConnection(); PreparedStatement ps = c.prepareStatement("select * from emp where id = ?")) {
            ps.setInt(1, 1);
            ps.execute();
            ps.getResultSet();
        }
        assertThat(this.factory.last().queryStrings()).containsExactly("select * from emp where id = ?");
        assertThat(this.factory.last().generatedKeys()).isFalse();
    }

    @Test
    void getResultSetUsesLatestExecution() throws Exception {
        this.ds = builder().build();
        try (Connection c = this.ds.getConnection(); Statement s = c.createStatement()) {
            s.execute("select id from emp");
            s.execute("select name from emp");
            s.getResultSet();
        }
        assertThat(this.factory.last().queryStrings()).containsExactly("select name from emp");
    }

    @Test
    void getGeneratedKeysPassesInsertAndFlag() throws Exception {
        this.ds = builder().build();
        try (Connection c = this.ds.getConnection();
             PreparedStatement ps = c.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.executeUpdate();
            ps.getGeneratedKeys();
        }
        assertThat(this.factory.last().queryStrings()).containsExactly(INSERT);
        assertThat(this.factory.last().generatedKeys()).isTrue();
    }

    @Test
    void autoRetrievedGeneratedKeysPassInsertAndFlag() throws Exception {
        this.ds = builder().autoRetrieveGeneratedKeys(false, this.factory).build();
        try (Connection c = this.ds.getConnection();
             PreparedStatement ps = c.prepareStatement(INSERT, Statement.RETURN_GENERATED_KEYS)) {
            ps.executeUpdate();
            assertThat(this.factory.calls).hasSize(1);
        }
        assertThat(this.factory.last().queryStrings()).containsExactly(INSERT);
        assertThat(this.factory.last().generatedKeys()).isTrue();
    }

    @Test
    void queriesListIsUnmodifiable() throws Exception {
        this.ds = builder().build();
        try (Connection c = this.ds.getConnection(); Statement s = c.createStatement()) {
            s.executeQuery("select * from emp");
        }
        List<QueryInfo> queries = this.factory.last().queries();
        assertThatThrownBy(() -> queries.add(new QueryInfo("x"))).isInstanceOf(UnsupportedOperationException.class);
    }
}
