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
 * The built-in ResultSet proxies selected by {@link ResultSetProxyMode}.
 */
class ResultSetProxyModeTest {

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
    void repeatableReadModeAllowsRereading() throws Exception {
        DataSource ds = ProxyDataSourceBuilder.create(this.hsql)
                .repeatableReadResultSet().build();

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
    void simpleModeIsForwardOnly() throws Exception {
        DataSource ds = ProxyDataSourceBuilder.create(this.hsql).proxyResultSet().build();

        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("select name from emp where id = 1")) {
            rs.next();
            assertThatThrownBy(rs::beforeFirst).isInstanceOf(SQLException.class);
        }
    }

}
