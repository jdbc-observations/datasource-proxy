package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ProxyDataSourceBuilder#buildConnection(Connection)} proxies a single connection the same way a connection
 * from the proxy {@code DataSource} is proxied.
 */
class ProxyDataSourceBuilderBuildConnectionTest {

    private final List<QueryExecutionContext> contexts = new ArrayList<>();

    private final ProxyDataSourceListener listener = new ProxyDataSourceListener() {
        @Override
        public void afterQuery(QueryExecutionContext context) {
            ProxyDataSourceBuilderBuildConnectionTest.this.contexts.add(context);
        }
    };

    private DataSource hsql;

    private Connection raw;

    @BeforeEach
    void setUp() throws Exception {
        this.hsql = TestUtils.getDataSourceWithData();
        this.raw = this.hsql.getConnection();
    }

    @AfterEach
    void tearDown() throws Exception {
        this.raw.close();
        TestUtils.shutdown(this.hsql);
    }

    private void runQuery(Connection conn) throws Exception {
        try (Statement stmt = conn.createStatement()) {
            stmt.executeQuery("select id from emp").close();
        }
    }

    @Test
    void buildConnectionAppliesConfiguration() throws Exception {
        Connection proxy = ProxyDataSourceBuilder.create().name("myDs").listener(this.listener)
                .buildConnection(this.raw);

        runQuery(proxy);

        assertThat(proxy).isInstanceOf(ProxyJdbcObject.class);
        assertThat(((ProxyJdbcObject) proxy).getTarget()).isSameAs(this.raw);
        assertThat(this.contexts).hasSize(1);
        assertThat(this.contexts.get(0).getDataSourceName()).isEqualTo("myDs");
        assertThat(this.contexts.get(0).getConnectionId()).isNotNull();
    }

    @Test
    void buildConnectionReleasesConnectionId() throws Exception {
        DefaultConnectionIdManager idManager = new DefaultConnectionIdManager();
        Connection proxy = ProxyDataSourceBuilder.create().connectionIdManager(idManager).listener(this.listener)
                .buildConnection(this.raw);
        runQuery(proxy);
        String id = this.contexts.get(0).getConnectionId();
        assertThat(idManager.getOpenConnectionIds()).contains(id);

        proxy.close();

        assertThat(idManager.getOpenConnectionIds()).doesNotContain(id);
    }

    @Test
    void buildConnectionRetrievesIsolation() throws Exception {
        Connection proxy = ProxyDataSourceBuilder.create().retrieveIsolation().listener(this.listener)
                .buildConnection(this.raw);

        runQuery(proxy);

        assertThat(this.contexts.get(0).getIsolationLevel()).isEqualTo(this.raw.getTransactionIsolation());
    }

    @Test
    void buildConnectionReusedBuilderGivesDistinctIds() throws Exception {
        ProxyDataSourceBuilder builder = ProxyDataSourceBuilder.create().listener(this.listener);
        try (Connection raw2 = this.hsql.getConnection()) {
            runQuery(builder.buildConnection(this.raw));
            runQuery(builder.buildConnection(raw2));
        }

        assertThat(this.contexts).hasSize(2);
        assertThat(this.contexts.get(0).getConnectionId()).isNotEqualTo(this.contexts.get(1).getConnectionId());
    }

    @Test
    void buildConnectionWithoutDataSource() {
        Connection proxy = ProxyDataSourceBuilder.create().buildConnection(this.raw);

        assertThat(proxy).isInstanceOf(ProxyJdbcObject.class);
    }

}
