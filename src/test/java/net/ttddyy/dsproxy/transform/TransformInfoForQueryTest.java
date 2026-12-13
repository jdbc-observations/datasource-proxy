package net.ttddyy.dsproxy.transform;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.ProxyConfig;
import net.ttddyy.dsproxy.internal.JdbcProxies;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * @author Tadaya Tsuyukubo
 */
class TransformInfoForQueryTest {

    private TransformInfo transformInfo;

    @BeforeEach
    void setUp() {
        transformInfo = null;
    }

    private QueryTransformer getMockQueryTransformer(int timesToAnswer) {
        Answer<String> answer = new Answer<>() {
            public String answer(InvocationOnMock invocation) throws Throwable {
                transformInfo = (TransformInfo) invocation.getArguments()[0];
                return "modified-query";
            }
        };

        QueryTransformer queryTransformer = mock(QueryTransformer.class);
        for (int i = 0; i < timesToAnswer; i++) {
            when(queryTransformer.transformQuery(isA(TransformInfo.class))).then(answer);
        }

        return queryTransformer;
    }

    @Test
    void queryTransformerInStatement() throws Throwable {

        Statement stmt = mock(Statement.class);
        QueryTransformer queryTransformer = getMockQueryTransformer(1);
        ProxyConfig proxyConfig = ProxyConfig.Builder.create().queryTransformer(queryTransformer).build();

        InvocationHandler handler = Proxy.getInvocationHandler(JdbcProxies.createStatement(stmt, getConnectionInfo(), null, proxyConfig));

        Method method = Statement.class.getMethod("execute", String.class);
        Object[] args = new Object[]{"my-query"};
        handler.invoke(null, method, args);

        verify(queryTransformer).transformQuery(isA(TransformInfo.class));

        assertThat(transformInfo).isNotNull();
        assertThat(transformInfo.getClazz()).isEqualTo(Statement.class);
        assertThat(transformInfo.getQuery()).isEqualTo("my-query");
        assertThat(transformInfo.getDataSourceName()).isEqualTo("my-ds");
        assertThat(transformInfo.isBatch()).isFalse();
        assertThat(transformInfo.getCount()).isZero();

    }


    @Test
    void queryTransformerBatchInStatement() throws Throwable {

        Statement stmt = mock(Statement.class);
        QueryTransformer queryTransformer = getMockQueryTransformer(2);
        ProxyConfig proxyConfig = ProxyConfig.Builder.create().queryTransformer(queryTransformer).build();

        InvocationHandler handler = Proxy.getInvocationHandler(JdbcProxies.createStatement(stmt, getConnectionInfo(), null, proxyConfig));

        Method method = Statement.class.getMethod("addBatch", String.class);

        // first batch
        handler.invoke(null, method, new Object[]{"my-query-1"});

        verify(queryTransformer).transformQuery(isA(TransformInfo.class));
        assertThat(transformInfo).isNotNull();
        assertThat(transformInfo.getClazz()).isEqualTo(Statement.class);
        assertThat(transformInfo.getQuery()).isEqualTo("my-query-1");
        assertThat(transformInfo.getDataSourceName()).isEqualTo("my-ds");
        assertThat(transformInfo.isBatch()).isTrue();
        assertThat(transformInfo.getCount()).isZero();

        // second batch
        handler.invoke(null, method, new Object[]{"my-query-2"});

        verify(queryTransformer, times(2)).transformQuery(isA(TransformInfo.class));
        assertThat(transformInfo).isNotNull();
        assertThat(transformInfo.getClazz()).isEqualTo(Statement.class);
        assertThat(transformInfo.getQuery()).isEqualTo("my-query-2");
        assertThat(transformInfo.getDataSourceName()).isEqualTo("my-ds");
        assertThat(transformInfo.isBatch()).isTrue();
        assertThat(transformInfo.getCount()).isOne();

    }

    @Test
    void queryTransformerInConnectionHandlerForPrepareStatement() throws Throwable {

        Connection conn = mock(Connection.class);
        QueryTransformer queryTransformer = getMockQueryTransformer(1);
        ProxyConfig proxyConfig = ProxyConfig.Builder.create().queryTransformer(queryTransformer).build();

        InvocationHandler handler = Proxy.getInvocationHandler(JdbcProxies.createConnection(conn, getConnectionInfo(), proxyConfig));

        Method method = Connection.class.getMethod("prepareStatement", String.class);

        handler.invoke(null, method, new Object[]{"my-query"});

        verify(queryTransformer).transformQuery(isA(TransformInfo.class));
        assertThat(transformInfo).isNotNull();
        assertThat(transformInfo.getClazz()).isEqualTo(PreparedStatement.class);
        assertThat(transformInfo.getQuery()).isEqualTo("my-query");
        assertThat(transformInfo.getDataSourceName()).isEqualTo("my-ds");
        assertThat(transformInfo.isBatch()).isFalse();
        assertThat(transformInfo.getCount()).isZero();

    }

    @Test
    void queryTransformerInConnectionHandlerForPrepareCall() throws Throwable {

        Connection conn = mock(Connection.class);
        QueryTransformer queryTransformer = getMockQueryTransformer(1);
        ProxyConfig proxyConfig = ProxyConfig.Builder.create().queryTransformer(queryTransformer).build();

        InvocationHandler handler = Proxy.getInvocationHandler(JdbcProxies.createConnection(conn, getConnectionInfo(), proxyConfig));

        Method method = Connection.class.getMethod("prepareCall", String.class);

        handler.invoke(null, method, new Object[]{"my-query"});

        verify(queryTransformer).transformQuery(isA(TransformInfo.class));
        assertThat(transformInfo).isNotNull();
        assertThat(transformInfo.getClazz()).isEqualTo(CallableStatement.class);
        assertThat(transformInfo.getQuery()).isEqualTo("my-query");
        assertThat(transformInfo.getDataSourceName()).isEqualTo("my-ds");
        assertThat(transformInfo.isBatch()).isFalse();
        assertThat(transformInfo.getCount()).isZero();

    }

    private ConnectionInfo getConnectionInfo() {
        ConnectionInfo connectionInfo = new ConnectionInfo();
        connectionInfo.setDataSourceName("my-ds");
        return connectionInfo;
    }
}
