package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.ResultSetProxyMode;

import net.ttddyy.dsproxy.ProxyConfig;
import net.ttddyy.dsproxy.ProxyJdbcObject;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.listener.CallCheckMethodListener;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * @author Tadaya Tsuyukubo
 */
class ResultSetProxyHandlerTest {

    @Test
    void testToString() throws Throwable {

        ResultSet rs = mock(ResultSet.class);
        ResultSetProxyHandler handler = ResultSetProxyHandler.create(ResultSetProxyMode.SIMPLE, rs, List.of(), false, new ConnectionInfo(), mock(Statement.class), ProxyConfig.Builder.create().build());

        when(rs.toString()).thenReturn("my rs");

        Method method = Object.class.getMethod("toString");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isInstanceOf(String.class).isEqualTo(rs.getClass().getSimpleName() + " [my rs]");
    }

    @Test
    void testHashCode() throws Throwable {
        ResultSet rs = mock(ResultSet.class);
        ResultSetProxyHandler handler = ResultSetProxyHandler.create(ResultSetProxyMode.SIMPLE, rs, List.of(), false, new ConnectionInfo(), mock(Statement.class), ProxyConfig.Builder.create().build());

        Method method = Object.class.getMethod("hashCode");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isInstanceOf(Integer.class).isEqualTo(rs.hashCode());
    }

    @Test
    void equals() throws Throwable {
        ResultSet rs = mock(ResultSet.class);
        ResultSetProxyHandler handler = ResultSetProxyHandler.create(ResultSetProxyMode.SIMPLE, rs, List.of(), false, new ConnectionInfo(), mock(Statement.class), ProxyConfig.Builder.create().build());

        Method method = Object.class.getMethod("equals", Object.class);

        // equals(null)
        Object result = handler.invoke(null, method, new Object[]{null});
        assertThat(result).isEqualTo(false);

        // equals(true)
        result = handler.invoke(null, method, new Object[]{rs});
        assertThat(result).isEqualTo(true);
    }

    @Test
    void methodExecutionListener() throws Throwable {
        CallCheckMethodListener listener = new CallCheckMethodListener();
        ProxyConfig proxyConfig = ProxyConfig.Builder.create().listener(listener).build();
        ResultSet rs = mock(ResultSet.class);
        ConnectionInfo connectionInfo = new ConnectionInfo();

        ResultSetProxyHandler handler = ResultSetProxyHandler.create(ResultSetProxyMode.SIMPLE, rs, List.of(), false, connectionInfo, mock(Statement.class), proxyConfig);

        Method method = ResultSet.class.getMethod("close");
        handler.invoke(null, method, new Object[]{});

        assertThat(listener.isBeforeMethodCalled()).isTrue();
        assertThat(listener.isAfterMethodCalled()).isTrue();

        MethodExecutionContext executionContext = listener.getAfterMethodContext();
        assertThat(executionContext.getMethod().getDeclaringClass()).as("method should come from interface").isSameAs(ResultSet.class);
        assertThat(executionContext.getMethod().getName()).isSameAs("close");
        assertThat(executionContext.getTarget()).isSameAs(rs);
        assertThat(executionContext.getConnectionInfo()).isSameAs(connectionInfo);
    }

    @Test
    void proxyConfig() throws Throwable {
        ResultSet rs = mock(ResultSet.class);
        ProxyConfig proxyConfig = ProxyConfig.Builder.create().build();
        ResultSetProxyHandler handler = ResultSetProxyHandler.create(ResultSetProxyMode.SIMPLE, rs, List.of(), false, null, mock(Statement.class), proxyConfig);
        Method method = ProxyJdbcObject.class.getMethod("getProxyConfig");
        Object result = handler.invoke(null, method, null);
        assertThat(result).isSameAs(proxyConfig);
    }

    @Test
    void getStatementReturnsProxyStatement() throws Throwable {
        ResultSet rs = mock(ResultSet.class);
        Statement proxyStatement = mock(Statement.class);
        ResultSetProxyHandler handler = ResultSetProxyHandler.create(ResultSetProxyMode.SIMPLE, rs, List.of(), false, new ConnectionInfo(), proxyStatement, ProxyConfig.Builder.create().build());

        Object result = handler.invoke(null, ResultSet.class.getMethod("getStatement"), null);

        assertThat(result).isSameAs(proxyStatement);
        verify(rs).getStatement();  // original still consulted
    }

    @Test
    void getStatementPropagatesDriverException() throws Throwable {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getStatement()).thenThrow(new SQLException("closed"));
        ResultSetProxyHandler handler = ResultSetProxyHandler.create(ResultSetProxyMode.SIMPLE, rs, List.of(), false, new ConnectionInfo(), mock(Statement.class), ProxyConfig.Builder.create().build());

        assertThatThrownBy(() -> handler.invoke(null, ResultSet.class.getMethod("getStatement"), null))
                .isInstanceOf(SQLException.class).hasMessage("closed");
    }

}
