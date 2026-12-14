package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.internal.JdbcProxies;
import net.ttddyy.dsproxy.internal.SimpleResultSetProxyHandlerFactory;

import org.junit.jupiter.api.Test;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * @author Tadaya Tsuyukubo
 */
class NativeJdbcExtractUtilsTest {

    @Test
    void getConnection() {
        Connection source = mock(Connection.class);
        Connection proxy = JdbcProxies.createConnection(source, getConnectionInfo(), ProxyConfig.Builder.create().build());

        // check proxy
        Connection result = NativeJdbcExtractUtils.getConnection(proxy);
        assertThat(result).isSameAs(source);

        // check non-proxy
        result = NativeJdbcExtractUtils.getConnection(source);
        assertThat(result).isSameAs(source);
    }

    @Test
    void getConnectionUnwrapsNestedProxies() {
        Connection source = mock(Connection.class);
        ProxyConfig proxyConfig = ProxyConfig.Builder.create().build();
        Connection inner = JdbcProxies.createConnection(source, getConnectionInfo(), proxyConfig);
        Connection outer = JdbcProxies.createConnection(inner, getConnectionInfo(), proxyConfig);

        assertThat(NativeJdbcExtractUtils.getConnection(outer)).isSameAs(source);
    }

    @Test
    void getStatement() {
        Statement source = mock(Statement.class);
        Statement proxy = JdbcProxies.createStatement(source, getConnectionInfo(), null, ProxyConfig.Builder.create().build());

        // check proxy
        Statement result = NativeJdbcExtractUtils.getStatement(proxy);
        assertThat(result).isSameAs(source);

        // check non-proxy
        result = NativeJdbcExtractUtils.getStatement(source);
        assertThat(result).isSameAs(source);
    }

    @Test
    void getPreparedStatement() {
        PreparedStatement source = mock(PreparedStatement.class);
        PreparedStatement proxy = JdbcProxies.createPreparedStatement(source, null, getConnectionInfo(), null, ProxyConfig.Builder.create().build(), false);

        // check proxy
        PreparedStatement result = NativeJdbcExtractUtils.getPreparedStatement(proxy);
        assertThat(result).isSameAs(source);

        // check non-proxy
        result = NativeJdbcExtractUtils.getPreparedStatement(source);
        assertThat(result).isSameAs(source);
    }

    @Test
    void getCallableStatement() {
        CallableStatement source = mock(CallableStatement.class);
        CallableStatement proxy = JdbcProxies.createCallableStatement(source, null, getConnectionInfo(), null, ProxyConfig.Builder.create().build());

        // check proxy
        CallableStatement result = NativeJdbcExtractUtils.getCallableStatement(proxy);
        assertThat(result).isSameAs(source);

        // check non-proxy
        result = NativeJdbcExtractUtils.getCallableStatement(source);
        assertThat(result).isSameAs(source);
    }

    @Test
    void getResultSet() {
        ResultSet source = mock(ResultSet.class);
        ProxyConfig proxyConfig = ProxyConfig.Builder.create()
                .resultSetProxyHandlerFactory(new SimpleResultSetProxyHandlerFactory()).build();
        ResultSet proxy = JdbcProxies.createResultSet(source, List.of(), getConnectionInfo(), null, proxyConfig);

        assertThat(NativeJdbcExtractUtils.getResultSet(proxy)).isSameAs(source);
        assertThat(NativeJdbcExtractUtils.getResultSet(source)).isSameAs(source);
    }

    @Test
    void getDataSource() {
        DataSource source = mock(DataSource.class);
        DataSource proxy = JdbcProxies.createDataSource(source, ProxyConfig.Builder.create().build());

        assertThat(NativeJdbcExtractUtils.getDataSource(proxy)).isSameAs(source);
        assertThat(NativeJdbcExtractUtils.getDataSource(source)).isSameAs(source);
    }

    private ConnectionInfo getConnectionInfo() {
        ConnectionInfo connectionInfo = new ConnectionInfo();
        connectionInfo.setDataSourceName("myDs");
        return connectionInfo;
    }
}
