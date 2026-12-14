package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.JdbcProxyFactory;
import net.ttddyy.dsproxy.ProxyConfig;
import net.ttddyy.dsproxy.ProxyJdbcObject;
import net.ttddyy.dsproxy.ResultSetProxyHandlerFactory;
import net.ttddyy.dsproxy.TestUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.io.Closeable;
import java.lang.reflect.InvocationHandler;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

/**
 * A custom {@link JdbcProxyFactory} only creates proxy objects; {@link JdbcProxies} builds the handler and
 * passes the interfaces every proxy must implement.
 */
class JdbcProxiesTest {

    /** Records each call and delegates to the default factory. */
    static class RecordingFactory implements JdbcProxyFactory {
        final List<Class<?>> jdbcTypes = new ArrayList<>();
        final List<List<Class<?>>> extras = new ArrayList<>();

        @Override
        public <T> T createProxy(Object target, InvocationHandler handler, Class<T> jdbcType, Class<?>... extraInterfaces) {
            this.jdbcTypes.add(jdbcType);
            this.extras.add(List.of(extraInterfaces));
            return JdbcProxyFactory.DEFAULT.createProxy(target, handler, jdbcType, extraInterfaces);
        }
    }

    private final RecordingFactory recording = new RecordingFactory();

    private final ProxyConfig config = ProxyConfig.Builder.create()
            .jdbcProxyFactory(this.recording)
            .resultSetProxyHandlerFactory(ResultSetProxyHandlerFactory.DEFAULT)
            .generatedKeysProxyHandlerFactory(ResultSetProxyHandlerFactory.DEFAULT)
            .build();

    private DataSource hsql;

    @AfterEach
    void shutdown() throws Exception {
        if (this.hsql != null) {
            TestUtils.shutdown(this.hsql);
        }
    }

    @Test
    void customFactoryReceivesInterfaces() throws Exception {
        DataSource target = mock(DataSource.class, withSettings().extraInterfaces(Closeable.class));

        DataSource proxy = JdbcProxies.createDataSource(target, this.config);

        assertThat(this.recording.jdbcTypes).containsExactly(DataSource.class);
        assertThat(this.recording.extras.get(0)).contains(ProxyJdbcObject.class, Closeable.class);
        assertThat(proxy).isInstanceOf(Closeable.class);
        ((Closeable) proxy).close();
        verify((Closeable) target, times(1)).close();

        JdbcProxies.createConnection(mock(Connection.class), new net.ttddyy.dsproxy.ConnectionInfo(), this.config);
        assertThat(this.recording.extras.get(1)).containsExactly(ProxyJdbcObject.class);
    }

    @Test
    void customFactoryProxiesWholeTree() throws Exception {
        this.hsql = TestUtils.getDataSourceWithData();
        DataSource ds = JdbcProxies.createDataSource(this.hsql, this.config);

        try (Connection conn = ds.getConnection();
             Statement stmt = conn.createStatement();
             PreparedStatement ps = conn.prepareStatement("select id from emp");
             CallableStatement cs = conn.prepareCall("call abs(-1)");
             ResultSet rs = ps.executeQuery()) {
            assertThat(List.of(ds, conn, stmt, ps, cs, rs)).allMatch(ProxyJdbcObject.class::isInstance);
        }
        assertThat(this.recording.jdbcTypes).containsExactly(DataSource.class, Connection.class, Statement.class,
                PreparedStatement.class, CallableStatement.class, ResultSet.class);
    }

    @Test
    void logicIsInvocationHandler() {
        Object connectionHandler = new ConnectionProxyHandler(mock(Connection.class), new net.ttddyy.dsproxy.ConnectionInfo(), this.config);
        Object resultSetHandler = ResultSetProxyHandlerFactory.DEFAULT.create(mock(ResultSet.class), List.of(), false,
                new net.ttddyy.dsproxy.ConnectionInfo(), mock(Statement.class), this.config);

        assertThat(connectionHandler).isInstanceOf(InvocationHandler.class);
        assertThat(resultSetHandler).isInstanceOf(InvocationHandler.class);
    }

    @Test
    void statementGetConnectionReturnsProxy() throws Exception {
        this.hsql = TestUtils.getDataSourceWithData();
        DataSource ds = JdbcProxies.createDataSource(this.hsql, this.config);

        try (Connection conn = ds.getConnection(); Statement stmt = conn.createStatement()) {
            assertThat(stmt.getConnection()).isSameAs(conn);
        }
    }

}
