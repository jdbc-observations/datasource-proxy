package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import net.ttddyy.dsproxy.listener.ResultRowContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLTransientException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * End-to-end tests for {@link JdbcInterceptor} through the proxies.
 */
class JdbcInterceptorTest {

    private static final String SELECT = "select id from emp order by id";

    private DataSource jdbcDataSource;
    private final List<String> calls = new ArrayList<>();
    private final List<JdbcInvocation> invocations = new ArrayList<>();
    private final List<QueryExecutionContext> beforeQueries = new ArrayList<>();
    private final List<QueryExecutionContext> afterQueries = new ArrayList<>();
    private final List<ResultRowContext> rows = new ArrayList<>();

    private final JdbcInterceptor recorder = invocation -> {
        this.calls.add(invocation.getMethod().getDeclaringClass().getSimpleName() + "." + invocation.getMethod().getName());
        this.invocations.add(invocation);
        return invocation.proceed();
    };

    private final ProxyDataSourceListener queryRecorder = new ProxyDataSourceListener() {
        @Override
        public void beforeQuery(QueryExecutionContext context) {
            beforeQueries.add(context);
        }

        @Override
        public void afterQuery(QueryExecutionContext context) {
            afterQueries.add(context);
        }

        @Override
        public void eachResultRow(ResultRowContext context) {
            rows.add(context);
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
        return ProxyDataSourceBuilder.create(this.jdbcDataSource).listener(this.queryRecorder);
    }

    @Test
    void seesOneCallPerDriverCall() throws Exception {
        DataSource ds = builder().proxyResultSet().interceptor(this.recorder).build();
        Connection conn = ds.getConnection();
        Statement stmt = conn.createStatement();
        ResultSet rs = stmt.executeQuery(SELECT);
        rs.next();
        rs.getInt(1);
        rs.close();
        stmt.close();
        conn.close();
        assertThat(this.calls).containsExactly("DataSource.getConnection", "Connection.createStatement",
                "Statement.executeQuery", "ResultSet.next", "ResultSet.getInt", "ResultSet.close", "Statement.close",
                "Connection.close");
    }

    @Test
    void commonMethodsNotIntercepted() throws Exception {
        DataSource ds = builder().interceptor(this.recorder).build();
        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            this.calls.clear();
            conn.toString();
            conn.hashCode();
            ((ProxyJdbcObject) conn).getTarget();
            conn.unwrap(Connection.class);
            stmt.getConnection();
            assertThat(this.calls).isEmpty();
        }
    }

    @Test
    void queryContextOnlyForExecution() throws Exception {
        DataSource ds = builder().proxyResultSet().interceptor(this.recorder).build();
        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(SELECT)) {
            rs.next();
        }
        // getConnection, createStatement, executeQuery, next
        assertThat(this.invocations.get(1).getQueryContext()).isNull();
        QueryExecutionContext queryContext = this.invocations.get(2).getQueryContext();
        assertThat(queryContext).isNotNull();
        assertThat(queryContext.getQueries()).extracting(QueryInfo::getQuery).containsExactly(SELECT);
        assertThat(this.invocations.get(3).getQueryContext()).isNull();
    }

    @Test
    void queryContextNullForGetResultSetAndGetGeneratedKeys() throws Exception {
        DataSource ds = builder().proxyResultSet().proxyGeneratedKeys().interceptor(this.recorder).build();
        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.execute(SELECT);
            stmt.getResultSet().close();
            stmt.executeUpdate("insert into emp_with_auto_id (name) values ('x')", Statement.RETURN_GENERATED_KEYS);
            stmt.getGeneratedKeys().close();
        }
        assertThat(this.invocations).filteredOn(i -> i.getMethod().getName().equals("getResultSet")).singleElement()
                .satisfies(i -> assertThat(i.getQueryContext()).isNull());
        assertThat(this.invocations).filteredOn(i -> i.getMethod().getName().equals("getGeneratedKeys")).singleElement()
                .satisfies(i -> assertThat(i.getQueryContext()).isNull());
    }

    @Test
    void interceptorSeesTransformedSql() throws Exception {
        DataSource ds = builder().queryTransformer(info -> info.getQuery() + " ").interceptor(this.recorder).build();
        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.executeQuery(SELECT).close();
        }
        assertThat(this.invocations.get(2).getArgs()[0]).isEqualTo(SELECT + " ");
    }

    @Test
    void interceptorSeesBeforeMethodReplacement() throws Exception {
        ProxyDataSourceListener replacer = new ProxyDataSourceListener() {
            @Override
            public void beforeMethod(MethodExecutionContext context) {
                if ("nativeSQL".equals(context.getMethod().getName())) {
                    context.setMethodArgs(new Object[]{"select 2"});
                }
            }
        };
        DataSource ds = builder().listener(replacer).interceptor(this.recorder).build();
        try (Connection conn = ds.getConnection()) {
            conn.nativeSQL("select 1");
        }
        assertThat(this.invocations.get(1).getMethod().getName()).isEqualTo("nativeSQL");
        assertThat(this.invocations.get(1).getArgs()).containsExactly("select 2");
    }

    @Test
    void retryRunsListenersOnce() throws Exception {
        int[] attempts = {0};
        JdbcInterceptor retry = invocation -> {
            if (!"executeUpdate".equals(invocation.getMethod().getName())) {
                return invocation.proceed();
            }
            for (; ; ) {
                try {
                    if (++attempts[0] == 1) {
                        throw new SQLException("deadlock");
                    }
                    return invocation.proceed();
                } catch (SQLException ex) {
                    if (attempts[0] >= 2) {
                        throw ex;
                    }
                }
            }
        };
        DataSource ds = builder().interceptor(retry).build();
        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            assertThat(stmt.executeUpdate("insert into emp (id, name) values (3, 'baz')")).isEqualTo(1);
        }
        assertThat(attempts[0]).isEqualTo(2);
        assertThat(this.beforeQueries).hasSize(1);
        assertThat(this.afterQueries).hasSize(1);
        assertThat(this.afterQueries.get(0).isSuccess()).isTrue();
        assertThat(TestUtils.countTable(this.jdbcDataSource, "emp")).isEqualTo(3);
    }

    @Test
    void fakeResultSetIsWrapped() throws Exception {
        ResultSet fake = mock(ResultSet.class);
        when(fake.next()).thenReturn(true, false);
        JdbcInterceptor faker = invocation -> "executeQuery".equals(invocation.getMethod().getName()) ? fake : invocation.proceed();
        DataSource ds = builder().proxyResultSet().interceptor(faker).build();
        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            ResultSet rs = stmt.executeQuery(SELECT);
            assertThat(rs).isInstanceOf(ProxyJdbcObject.class);
            assertThat(((ProxyJdbcObject) rs).getTarget()).isSameAs(fake);
            while (rs.next()) {
            }
            assertThat(this.rows).hasSize(1);
            assertThat(this.afterQueries.get(0).getResult()).isSameAs(rs);
        }
    }

    @Test
    void driverExceptionReachesAfterQuery() throws Exception {
        DataSource ds = builder().interceptor(this.recorder).build();
        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            SQLException thrown = (SQLException) org.assertj.core.api.Assertions.catchThrowable(
                    () -> stmt.executeQuery("select * from no_such_table"));
            assertThat((Throwable) thrown).isNotNull();
            assertThat(this.afterQueries.get(0).isSuccess()).isFalse();
            assertThat((Object) this.afterQueries.get(0).getThrowable()).isSameAs(thrown);
        }
    }

    @Test
    void translatedExceptionWins() throws Exception {
        SQLTransientException translated = new SQLTransientException("translated");
        JdbcInterceptor translator = invocation -> {
            try {
                return invocation.proceed();
            } catch (SQLException ex) {
                throw translated;
            }
        };
        DataSource ds = builder().interceptor(translator).build();
        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            assertThatThrownBy(() -> stmt.executeQuery("select * from no_such_table")).isSameAs(translated);
            assertThat(this.afterQueries.get(0).getThrowable()).isSameAs(translated);
        }
    }

    @Test
    void repeatableReadReplaysNotIntercepted() throws Exception {
        DataSource ds = builder().repeatableReadResultSet().interceptor(this.recorder).build();
        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(SELECT)) {
            while (rs.next()) {
            }
            rs.beforeFirst();
            while (rs.next()) {
            }
        }
        // 2 rows: first pass calls next() 3 times; replay and beforeFirst stay in the cache
        assertThat(this.calls).filteredOn(c -> c.equals("ResultSet.next")).hasSize(3);
        assertThat(this.calls).doesNotContain("ResultSet.beforeFirst");
    }

    @Test
    void helperCallsNotIntercepted() throws Exception {
        DataSource ds = builder().autoRetrieveGeneratedKeys(false)
                .parameterTransformer((replacer, info) -> replacer.setString(1, "qux"))
                .interceptor(this.recorder).build();
        try (Connection conn = ds.getConnection();
             PreparedStatement ps = conn.prepareStatement("insert into emp_with_auto_id (name) values (?)",
                     Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, "baz");
            ps.executeUpdate();
        }
        assertThat(this.calls).doesNotContain("Statement.getGeneratedKeys");
        assertThat(this.calls).filteredOn(c -> c.equals("PreparedStatement.setString")).hasSize(1);
        assertThat(this.calls).doesNotContain("PreparedStatement.clearParameters");
    }

    private static JdbcInterceptor returnNullFor(String methodName) {
        return invocation -> methodName.equals(invocation.getMethod().getName()) ? null : invocation.proceed();
    }

    @Test
    void nullConnectionFromInterceptorFailsClearly() {
        DataSource ds = builder().interceptor(returnNullFor("getConnection")).build();
        assertThatThrownBy(ds::getConnection).isInstanceOf(NullPointerException.class)
                .hasMessage("DataSource.getConnection returned null; an interceptor must not return null for it");
    }

    @Test
    void nullStatementFromInterceptorFailsClearly() throws Exception {
        DataSource ds = builder().interceptor(returnNullFor("createStatement")).build();
        try (Connection conn = ds.getConnection()) {
            assertThatThrownBy(conn::createStatement).isInstanceOf(NullPointerException.class)
                    .hasMessage("Connection.createStatement returned null; an interceptor must not return null for it");
        }
    }

    @Test
    void nullGeneratedKeysFromInterceptorFailsClearly() throws Exception {
        DataSource ds = builder().proxyGeneratedKeys().interceptor(returnNullFor("getGeneratedKeys")).build();
        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("insert into emp_with_auto_id (name) values ('x')", Statement.RETURN_GENERATED_KEYS);
            assertThatThrownBy(stmt::getGeneratedKeys).isInstanceOf(NullPointerException.class)
                    .hasMessage("Statement.getGeneratedKeys returned null; an interceptor must not return null for it");
        }
    }

    @Test
    void interceptorsComeFromProxyNotFromListenerContext() throws Exception {
        ProxyDataSourceListener configClearer = new ProxyDataSourceListener() {
            @Override
            public void beforeMethod(MethodExecutionContext context) {
                context.setProxyConfig(null);
            }
        };
        DataSource ds = builder().listener(configClearer).interceptor(this.recorder).build();
        try (Connection conn = ds.getConnection()) {
            conn.getAutoCommit();
        }
        assertThat(this.calls).contains("DataSource.getConnection", "Connection.getAutoCommit");
    }
}
