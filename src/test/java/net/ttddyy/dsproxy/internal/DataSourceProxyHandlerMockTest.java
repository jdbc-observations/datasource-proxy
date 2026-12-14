package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.ProxyConfig;
import net.ttddyy.dsproxy.ProxyJdbcObject;

import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.listener.CallCheckMethodListener;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * @author Tadaya Tsuyukubo
 */
class DataSourceProxyHandlerMockTest {

    private static final String DS_NAME = "myDS";

    @Test
    void getConnection() throws Throwable {
        DataSource ds = mock(DataSource.class);
        DataSourceProxyHandler handler = getProxyHandler(ds);

        Method method = DataSource.class.getMethod("getConnection");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isInstanceOf(Connection.class);
        verifyConnection((Connection) result);
        verify(ds).getConnection();
    }

    private DataSourceProxyHandler getProxyHandler(DataSource ds) throws Throwable {
        ProxyDataSourceListener listener = mock(ProxyDataSourceListener.class);
        when(ds.getConnection()).thenReturn(mock(Connection.class));

        ProxyConfig proxyConfig = ProxyConfig.Builder.create()
                .dataSourceName(DS_NAME)
                .listener(listener)
                .build();
        return new DataSourceProxyHandler(ds, proxyConfig);
    }

    private void verifyConnection(Connection conn) {
        assertThat(conn).isNotNull();

        assertThat(Proxy.isProxyClass(conn.getClass())).isTrue();
        assertThat(conn).isInstanceOf(ProxyJdbcObject.class);

        assertThat(conn).isInstanceOf(ProxyJdbcObject.class);
    }

    @Test
    void getTarget() throws Throwable {
        DataSource ds = mock(DataSource.class);
        DataSourceProxyHandler handler = getProxyHandler(ds);

        Method method = ProxyJdbcObject.class.getMethod("getTarget");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isInstanceOf(DataSource.class);
        DataSource resultDS = (DataSource) result;
        assertThat(resultDS).isSameAs(ds);
    }

    @Test
    void unwrap() throws Throwable {
        DataSource ds = mock(DataSource.class);
        when(ds.unwrap(String.class)).thenReturn("called");

        DataSourceProxyHandler handler = getProxyHandler(ds);

        Method method = Connection.class.getMethod("unwrap", Class.class);
        Object result = handler.invoke(null, method, new Object[]{String.class});

        verify(ds).unwrap(String.class);
        assertThat(result).isEqualTo("called");
    }

    @Test
    void isWrapperFor() throws Throwable {
        DataSource ds = mock(DataSource.class);
        when(ds.isWrapperFor(String.class)).thenReturn(true);

        DataSourceProxyHandler handler = getProxyHandler(ds);

        Method method = Connection.class.getMethod("isWrapperFor", Class.class);
        Object result = handler.invoke(null, method, new Object[]{String.class});

        verify(ds).isWrapperFor(String.class);
        assertThat(result).isEqualTo(true);
    }

    @Test
    void testToString() throws Throwable {
        DataSource ds = mock(DataSource.class);

        when(ds.toString()).thenReturn("my ds");
        DataSourceProxyHandler handler = getProxyHandler(ds);

        Method method = Object.class.getMethod("toString");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isEqualTo(ds.getClass().getSimpleName() + " [my ds]");
    }

    @Test
    void testHashCode() throws Throwable {
        DataSource ds = mock(DataSource.class);
        DataSourceProxyHandler handler = getProxyHandler(ds);

        Method method = Object.class.getMethod("hashCode");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isEqualTo(ds.hashCode());
    }

    @Test
    void equals() throws Throwable {
        DataSource ds = mock(DataSource.class);
        DataSourceProxyHandler handler = getProxyHandler(ds);

        Method method = Object.class.getMethod("equals", Object.class);

        // equals(null)
        Object result = handler.invoke(null, method, new Object[]{null});
        assertThat(result).isEqualTo(false);

        // equals(true)
        result = handler.invoke(null, method, new Object[]{ds});
        assertThat(result).isEqualTo(true);
    }

    @Test
    void methodExecutionListener() throws Throwable {
        CallCheckMethodListener listener = new CallCheckMethodListener();

        DataSource ds = mock(DataSource.class);
        when(ds.getConnection()).thenReturn(mock(Connection.class));

        ProxyConfig proxyConfig = ProxyConfig.Builder.create()
                .dataSourceName(DS_NAME)
                .listener(listener)
                .build();
        DataSourceProxyHandler handler = new DataSourceProxyHandler(ds, proxyConfig);


        Method method = DataSource.class.getMethod("getConnection");
        handler.invoke(null, method, new Object[]{});

        assertThat(listener.isBeforeMethodCalled()).isTrue();
        assertThat(listener.isAfterMethodCalled()).isTrue();

        MethodExecutionContext executionContext = listener.getAfterMethodContext();
        assertThat(executionContext.getMethod().getDeclaringClass()).as("method should come from interface").isSameAs(DataSource.class);
        assertThat(executionContext.getMethod().getName()).isSameAs("getConnection");
        assertThat(executionContext.getTarget()).isSameAs(ds);
        assertThat(executionContext.getConnectionInfo()).isNotNull();
    }

    @Test
    void proxyConfig() throws Throwable {
        DataSource ds = mock(DataSource.class);
        ProxyConfig proxyConfig = ProxyConfig.Builder.create().build();
        DataSourceProxyHandler handler = new DataSourceProxyHandler(ds, proxyConfig);

        Method method = ProxyJdbcObject.class.getMethod("getProxyConfig");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isSameAs(proxyConfig);
    }

}
