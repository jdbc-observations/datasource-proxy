package net.ttddyy.dsproxy.internal;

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
class ProxyLogicArgsContractTest {

    private final ProxyConfig proxyConfig = ProxyConfig.Builder.create().build();

    private final ConnectionInfo connectionInfo = new ConnectionInfo();

    @Test
    void dataSourceLogicAcceptsEmptyArgs() throws Throwable {
        DataSource ds = mock(DataSource.class);
        when(ds.getLoginTimeout()).thenReturn(7);
        DataSourceProxyLogic logic = new DataSourceProxyLogic(ds, this.proxyConfig);
        Method method = DataSource.class.getMethod("getLoginTimeout");

        assertThat(logic.invoke(mock(DataSource.class), method, null)).isEqualTo(7);
        assertThat(logic.invoke(mock(DataSource.class), method, new Object[0])).isEqualTo(7);
    }

    @Test
    void connectionLogicAcceptsEmptyArgs() throws Throwable {
        Connection conn = mock(Connection.class);
        when(conn.getAutoCommit()).thenReturn(true);
        ConnectionProxyLogic logic = new ConnectionProxyLogic(conn, this.connectionInfo, this.proxyConfig);
        Method method = Connection.class.getMethod("getAutoCommit");

        assertThat(logic.invoke(mock(Connection.class), method, null)).isEqualTo(true);
        assertThat(logic.invoke(mock(Connection.class), method, new Object[0])).isEqualTo(true);
    }

    @Test
    void statementLogicAcceptsEmptyArgs() throws Throwable {
        Statement stmt = mock(Statement.class);
        when(stmt.getMaxRows()).thenReturn(3);
        StatementProxyLogic logic = StatementProxyLogic.Builder.create()
                .statement(stmt, StatementType.STATEMENT)
                .connectionInfo(this.connectionInfo)
                .proxyConnection(mock(Connection.class))
                .proxyConfig(this.proxyConfig)
                .build();
        Method method = Statement.class.getMethod("getMaxRows");

        assertThat(logic.invoke(mock(Statement.class), method, null)).isEqualTo(3);
        assertThat(logic.invoke(mock(Statement.class), method, new Object[0])).isEqualTo(3);
    }

    @Test
    void resultSetLogicAcceptsEmptyArgs() throws Throwable {
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true);
        SimpleResultSetProxyLogic logic = new SimpleResultSetProxyLogic(rs, List.of(), false, this.connectionInfo, mock(Statement.class), this.proxyConfig);
        Method method = ResultSet.class.getMethod("next");

        assertThat(logic.invoke(mock(ResultSet.class), method, null)).isEqualTo(true);
        assertThat(logic.invoke(mock(ResultSet.class), method, new Object[0])).isEqualTo(true);
    }

}
