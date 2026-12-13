package net.ttddyy.dsproxy.transform;

import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.TestUtils;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.proxy.jdk.JdkJdbcProxyFactory;
import org.hsqldb.jdbc.JDBCDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.BatchUpdateException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * @author Tadaya Tsuyukubo
 */
class StatementQueryTransformTest {

    private DataSource rawDatasource;
    private List<String> interceptedQueries = new ArrayList<>();

    @BeforeEach
    void setup() throws Exception {
        // real datasource
        JDBCDataSource rawDataSource = new JDBCDataSource();
        rawDataSource.setDatabase("jdbc:hsqldb:mem:aname");
        rawDataSource.setUser("sa");
        this.rawDatasource = rawDataSource;

        // populate datasource
        Statement stat = rawDataSource.getConnection().createStatement();
        stat.addBatch("create table foo ( id integer primary key, name varchar(10) );");
        stat.addBatch("create table bar ( id integer primary key, name varchar(10) );");
        stat.addBatch("insert into foo ( id, name )values (1, 'foo');");
        stat.addBatch("insert into bar ( id, name )values (100, 'bar');");
        stat.executeBatch();
    }


    @AfterEach
    void teardown() throws Exception {
        TestUtils.shutdown(rawDatasource);
        interceptedQueries.clear();
    }


    private Connection getProxyConnectionForSelect() throws Exception {
        return getProxyConnection(true);
    }

    private Connection getProxyConnectionForUpdate() throws Exception {
        return getProxyConnection(false);
    }

    private Connection getProxyConnection(final boolean isSelect) throws Exception {

        QueryTransformer transformer = new QueryTransformer() {
            public String transformQuery(TransformInfo transformInfo) {
                interceptedQueries.add(transformInfo.getQuery());
                return isSelect ? "SELECT * FROM bar" : "UPDATE bar SET name = 'BAR'";
            }
        };

        ProxyDataSourceListener queryListener = mock(ProxyDataSourceListener.class);
        ProxyConfig proxyConfig = ProxyConfig.Builder.create()
                .listener(queryListener)
                .queryTransformer(transformer)
                .build();

        ConnectionInfo connectionInfo = new ConnectionInfo();
        connectionInfo.setDataSourceName("myDS");

        return new JdkJdbcProxyFactory().createConnection(rawDatasource.getConnection(), connectionInfo, proxyConfig);
    }


    @Test
    void executeWithSelect() throws Exception {
        Statement stat = getProxyConnectionForSelect().createStatement();
        boolean result = stat.execute("SELECT name FROM foo");
        assertThat(result).isTrue();

        // verify intercepted query
        assertThat(interceptedQueries).hasSize(1).contains("SELECT name FROM foo");
    }

    @Test
    void executeWithUpdate() throws Exception {
        // stmt.execute() with update statement. (expect false)
        Statement stat = getProxyConnectionForUpdate().createStatement();
        boolean result = stat.execute("UPDATE foo SET name = 'FOO'");
        assertThat(result).isFalse();

        // verify intercepted query
        assertThat(interceptedQueries).hasSize(1).contains("UPDATE foo SET name = 'FOO'");

        // verify bar is updated instead of foo
        ResultSet rs = rawDatasource.getConnection().createStatement().executeQuery("SELECT name FROM foo");
        assertThat(rs.next()).isTrue();
        assertThat(rs.getString("name")).isEqualTo("foo");
        rs = rawDatasource.getConnection().createStatement().executeQuery("SELECT name FROM bar");
        assertThat(rs.next()).isTrue();
        assertThat(rs.getString("name")).isEqualTo("BAR");
    }

    @Test
    void executeQuery() throws Exception {
        Statement stat = getProxyConnectionForSelect().createStatement();
        ResultSet resultSet = stat.executeQuery("SELECT name FROM foo");
        assertThat(resultSet.next()).isTrue();
        assertThat(resultSet.getInt("id")).isEqualTo(100);
        assertThat(resultSet.getString("name")).isEqualTo("bar");

        assertThat(interceptedQueries).hasSize(1).contains("SELECT name FROM foo");
    }

    @Test
    void executeUpdate() throws Exception {
        Statement stat = getProxyConnectionForUpdate().createStatement();
        int count = stat.executeUpdate("UPDATE foo SET name = 'FOO'");
        assertThat(count).isOne();

        assertThat(interceptedQueries).hasSize(1).contains("UPDATE foo SET name = 'FOO'");

        // verify bar is updated instead of foo
        ResultSet rs = rawDatasource.getConnection().createStatement().executeQuery("SELECT name FROM foo");
        assertThat(rs.next()).isTrue();
        assertThat(rs.getString("name")).isEqualTo("foo");
        rs = rawDatasource.getConnection().createStatement().executeQuery("SELECT name FROM bar");
        assertThat(rs.next()).isTrue();
        assertThat(rs.getString("name")).isEqualTo("BAR");
    }

    @Test
    void executeBatch() throws Exception {
        Statement stat = getProxyConnectionForUpdate().createStatement();
        stat.addBatch("UPDATE foo SET name = 'FOO1'");
        stat.addBatch("UPDATE foo SET name = 'FOO2'");
        int[] result = stat.executeBatch();
        assertThat(result).containsSequence(1, 1);

        assertThat(interceptedQueries).containsExactly("UPDATE foo SET name = 'FOO1'", "UPDATE foo SET name = 'FOO2'");

        // verify bar is updated instead of foo
        ResultSet rs = rawDatasource.getConnection().createStatement().executeQuery("SELECT name FROM foo");
        assertThat(rs.next()).isTrue();
        assertThat(rs.getString("name")).isEqualTo("foo");
        rs = rawDatasource.getConnection().createStatement().executeQuery("SELECT name FROM bar");
        assertThat(rs.next()).isTrue();
        assertThat(rs.getString("name")).isEqualTo("BAR");
    }

    @Test
    void clearBatch() throws Exception {
        Statement stat = getProxyConnectionForUpdate().createStatement();
        stat.addBatch("UPDATE foo SET name = 'FOO1'");
        stat.addBatch("UPDATE foo SET name = 'FOO2'");
        stat.clearBatch();
        int[] result = stat.executeBatch();
        assertThat(result).isEmpty();

        // The interceptor should be called even though the batch was cleared.
        assertThat(interceptedQueries).containsExactly("UPDATE foo SET name = 'FOO1'", "UPDATE foo SET name = 'FOO2'");

        // verify data should not be changed
        ResultSet rs = rawDatasource.getConnection().createStatement().executeQuery("SELECT name FROM foo");
        assertThat(rs.next()).isTrue();
        assertThat(rs.getString("name")).isEqualTo("foo");
        rs = rawDatasource.getConnection().createStatement().executeQuery("SELECT name FROM bar");
        assertThat(rs.next()).isTrue();
        assertThat(rs.getString("name")).isEqualTo("bar");
    }

    @Test
    void executeWithNullQuerySkipsTransformer() throws Exception {
        Statement st = getProxyConnectionForSelect().createStatement();
        assertThatThrownBy(() -> st.execute(null)).isInstanceOf(SQLException.class);
        assertThat(interceptedQueries).isEmpty();
    }

    @Test
    void addBatchWithNullQuerySkipsTransformerForNullOnly() throws Exception {
        Statement st = getProxyConnectionForUpdate().createStatement();
        st.addBatch("UPDATE foo SET name = 'x'");
        st.addBatch(null);
        assertThat(interceptedQueries).containsExactly("UPDATE foo SET name = 'x'");
        assertThatThrownBy(st::executeBatch).isInstanceOf(BatchUpdateException.class);
    }

}
