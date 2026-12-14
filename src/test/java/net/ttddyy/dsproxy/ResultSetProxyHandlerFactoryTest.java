package net.ttddyy.dsproxy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The built-in ResultSet handler is reached through {@link ResultSetProxyHandlerFactory} constants.
 */
class ResultSetProxyHandlerFactoryTest {

    private DataSource hsql;

    @BeforeEach
    void setUp() throws Exception {
        this.hsql = TestUtils.getDataSourceWithData();
    }

    @AfterEach
    void tearDown() throws Exception {
        TestUtils.shutdown(this.hsql);
    }

    @Test
    void repeatableReadConstantAllowsRereading() throws Exception {
        DataSource ds = ProxyDataSourceBuilder.create(this.hsql)
                .proxyResultSet(ResultSetProxyHandlerFactory.REPEATABLE_READ).build();

        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("select name from emp where id = 1")) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getString(1)).isEqualTo("foo");
            assertThat(rs.getString(1)).isEqualTo("foo");
            rs.beforeFirst();
            assertThat(rs.next()).isTrue();
            assertThat(rs.getString("name")).isEqualTo("foo");
        }
    }

    @Test
    void wrappingFactoryDelegatesByQuery() throws Exception {
        // the user guide example: repeatable read only for selected queries
        ResultSetProxyHandlerFactory factory = (resultSet, queries, generatedKeys, connectionInfo, proxyStatement, proxyConfig) -> {
            boolean match = queries.stream().anyMatch(q -> q.getQuery() != null && q.getQuery().contains("/* reread */"));
            return (match ? ResultSetProxyHandlerFactory.REPEATABLE_READ : ResultSetProxyHandlerFactory.DEFAULT)
                    .create(resultSet, queries, generatedKeys, connectionInfo, proxyStatement, proxyConfig);
        };
        DataSource ds = ProxyDataSourceBuilder.create(this.hsql).proxyResultSet(factory).build();

        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            try (ResultSet rs = stmt.executeQuery("select name from emp where id = 1 /* reread */")) {
                rs.next();
                rs.beforeFirst();  // repeatable read supports scrolling back over a forward-only result
                assertThat(rs.next()).isTrue();
            }
            try (ResultSet rs = stmt.executeQuery("select name from emp where id = 1")) {
                rs.next();
                assertThatThrownBy(rs::beforeFirst).isInstanceOf(SQLException.class);  // plain forward-only result
            }
        }
    }

}
