package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.ResultSetProxyMode;

import net.ttddyy.dsproxy.JdbcProxyFactory;
import net.ttddyy.dsproxy.ProxyConfig;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.StatementType;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Pins the {@link JdbcProxyFactory} contract that a no-arg method may arrive with {@code null} args (JDK proxies)
 * or an empty array (Spring {@code ProxyFactory}), with the same result.
 */
class ProxyHandlerArgsContractTest {

    private final ProxyConfig proxyConfig = ProxyConfig.Builder.create().build();

    private final ConnectionInfo connectionInfo = new ConnectionInfo();

    @Test
    void dataSourceHandlerAcceptsEmptyArgs() throws Throwable {
        DataSource ds = mock(DataSource.class);
        when(ds.getLoginTimeout()).thenReturn(7);
        DataSourceProxyHandler handler = new DataSourceProxyHandler(ds, this.proxyConfig);
        Method method = DataSource.class.getMethod("getLoginTimeout");

        assertThat(handler.invoke(mock(DataSource.class), method, null)).isEqualTo(7);
        assertThat(handler.invoke(mock(DataSource.class), method, new Object[0])).isEqualTo(7);
    }

    @Test
    void connectionHandlerAcceptsEmptyArgs() throws Throwable {
        Connection conn = mock(Connection.class);
        when(conn.getAutoCommit()).thenReturn(true);
        ConnectionProxyHandler handler = new ConnectionProxyHandler(conn, this.connectionInfo, this.proxyConfig);
        Method method = Connection.class.getMethod("getAutoCommit");

        assertThat(handler.invoke(mock(Connection.class), method, null)).isEqualTo(true);
        assertThat(handler.invoke(mock(Connection.class), method, new Object[0])).isEqualTo(true);
    }

    @Test
    void statementHandlerAcceptsEmptyArgs() throws Throwable {
        Statement stmt = mock(Statement.class);
        when(stmt.getMaxRows()).thenReturn(3);
        StatementProxyHandler handler = StatementProxyHandler.Builder.create()
                .statement(stmt, StatementType.STATEMENT)
                .connectionInfo(this.connectionInfo)
                .proxyConnection(mock(Connection.class))
                .proxyConfig(this.proxyConfig)
                .build();
        Method method = Statement.class.getMethod("getMaxRows");

        assertThat(handler.invoke(mock(Statement.class), method, null)).isEqualTo(3);
        assertThat(handler.invoke(mock(Statement.class), method, new Object[0])).isEqualTo(3);
    }

    @Test
    void resultSetHandlerAcceptsEmptyArgs() throws Throwable {
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true);
        ResultSetProxyHandler handler = ResultSetProxyHandler.create(ResultSetProxyMode.SIMPLE, rs, List.of(), false, this.connectionInfo, mock(Statement.class), this.proxyConfig);
        Method method = ResultSet.class.getMethod("next");

        assertThat(handler.invoke(mock(ResultSet.class), method, null)).isEqualTo(true);
        assertThat(handler.invoke(mock(ResultSet.class), method, new Object[0])).isEqualTo(true);
    }

}
