package net.ttddyy.dsproxy.transform;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.StatementType;
import net.ttddyy.dsproxy.internal.StatementProxyHandler;
import net.ttddyy.dsproxy.ProxyConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;

import java.lang.reflect.Method;
import java.sql.CallableStatement;
import java.sql.PreparedStatement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.only;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * @author Tadaya Tsuyukubo
 */
class TransformInfoForParametersTest {

    private TransformInfo transformInfo; // work around to pass obj in inner class

    @BeforeEach
    void setUp() {
        this.transformInfo = null;
    }

    private ParameterTransformer getMockParameterTransformer() {
        ParameterTransformer parameterTransformer = mock(ParameterTransformer.class);
        doAnswer(new Answer() {
            public Object answer(InvocationOnMock invocation) throws Throwable {
                // store called TransformInfo object to instance variable
                TransformInfoForParametersTest.this.transformInfo = (TransformInfo) invocation.getArguments()[1];
                return null;
            }
        }).when(parameterTransformer).transformParameters(isA(ParameterReplacer.class), isA(TransformInfo.class));
        return parameterTransformer;
    }


    @Test
    void paramTransformerInPreparedStatement() throws Throwable {

        ParameterTransformer parameterTransformer = getMockParameterTransformer();

        PreparedStatement ps = mock(PreparedStatement.class);
        StatementProxyHandler proxyHandler = getProxyHandler(ps, parameterTransformer);

        Method method = PreparedStatement.class.getMethod("execute");
        Object[] args = new Object[]{};
        proxyHandler.invoke(null, method, args);

        verify(parameterTransformer, only()).transformParameters(isA(ParameterReplacer.class), isA(TransformInfo.class));

        assertThat(this.transformInfo).isNotNull();
        assertThat(this.transformInfo.getClazz()).isAssignableFrom(ps.getClass());
        assertThat(this.transformInfo.getDataSourceName()).isEqualTo("my-ds");
        assertThat(this.transformInfo.getQuery()).isEqualTo("my-query");
        assertThat(this.transformInfo.isBatch()).isFalse();
        assertThat(this.transformInfo.getCount()).isZero();

    }

    @Test
    void paramTransformerBatchInPreparedStatement() throws Throwable {

        ParameterTransformer parameterTransformer = getMockParameterTransformer();

        PreparedStatement ps = mock(PreparedStatement.class);
        StatementProxyHandler proxyHandler = getProxyHandler(ps, parameterTransformer);

        Method method = PreparedStatement.class.getMethod("addBatch");
        Object[] args = new Object[]{};

        // first batch invocation
        proxyHandler.invoke(null, method, args);

        verify(parameterTransformer, times(1)).transformParameters(isA(ParameterReplacer.class), isA(TransformInfo.class));
        assertThat(this.transformInfo).isNotNull();
        assertThat(this.transformInfo.getClazz()).isAssignableFrom(ps.getClass());
        assertThat(this.transformInfo.getDataSourceName()).isEqualTo("my-ds");
        assertThat(this.transformInfo.getQuery()).isEqualTo("my-query");
        assertThat(this.transformInfo.isBatch()).isTrue();
        assertThat(this.transformInfo.getCount()).isZero();

        // second batch invocation
        proxyHandler.invoke(null, method, args);

        verify(parameterTransformer, times(2)).transformParameters(isA(ParameterReplacer.class), isA(TransformInfo.class));
        assertThat(this.transformInfo).isNotNull();
        assertThat(this.transformInfo.getClazz()).isAssignableFrom(ps.getClass());
        assertThat(this.transformInfo.getDataSourceName()).isEqualTo("my-ds");
        assertThat(this.transformInfo.getQuery()).isEqualTo("my-query");
        assertThat(this.transformInfo.isBatch()).isTrue();
        assertThat(this.transformInfo.getCount()).isOne();
    }

    @Test
    void paramTransformerInCallableStatement() throws Throwable {

        ParameterTransformer parameterTransformer = getMockParameterTransformer();

        CallableStatement cs = mock(CallableStatement.class);
        StatementProxyHandler proxyHandler = getProxyHandler(cs, parameterTransformer);

        Method method = PreparedStatement.class.getMethod("execute");
        Object[] args = new Object[]{};
        proxyHandler.invoke(null, method, args);

        verify(parameterTransformer, only()).transformParameters(isA(ParameterReplacer.class), isA(TransformInfo.class));

        assertThat(this.transformInfo).isNotNull();
        assertThat(this.transformInfo.getClazz()).isAssignableFrom(cs.getClass());
        assertThat(this.transformInfo.getDataSourceName()).isEqualTo("my-ds");
        assertThat(this.transformInfo.getQuery()).isEqualTo("my-query");
        assertThat(this.transformInfo.isBatch()).isFalse();
        assertThat(this.transformInfo.getCount()).isZero();

    }

    @Test
    void paramTransformerBatchInCallableStatement() throws Throwable {

        ParameterTransformer parameterTransformer = getMockParameterTransformer();

        CallableStatement cs = mock(CallableStatement.class);
        StatementProxyHandler proxyHandler = getProxyHandler(cs, parameterTransformer);

        Method method = PreparedStatement.class.getMethod("addBatch");
        Object[] args = new Object[]{};

        // first batch invocation
        proxyHandler.invoke(null, method, args);

        verify(parameterTransformer, times(1)).transformParameters(isA(ParameterReplacer.class), isA(TransformInfo.class));

        assertThat(this.transformInfo).isNotNull();
        assertThat(this.transformInfo.getClazz()).isAssignableFrom(cs.getClass());
        assertThat(this.transformInfo.getDataSourceName()).isEqualTo("my-ds");
        assertThat(this.transformInfo.getQuery()).isEqualTo("my-query");
        assertThat(this.transformInfo.isBatch()).isTrue();
        assertThat(this.transformInfo.getCount()).isZero();

        // second batch invocation
        proxyHandler.invoke(null, method, args);

        verify(parameterTransformer, times(2)).transformParameters(isA(ParameterReplacer.class), isA(TransformInfo.class));
        assertThat(this.transformInfo).isNotNull();
        assertThat(this.transformInfo.getClazz()).isAssignableFrom(cs.getClass());
        assertThat(this.transformInfo.getDataSourceName()).isEqualTo("my-ds");
        assertThat(this.transformInfo.getQuery()).isEqualTo("my-query");
        assertThat(this.transformInfo.isBatch()).isTrue();
        assertThat(this.transformInfo.getCount()).isOne();

    }


    private StatementProxyHandler getProxyHandler(PreparedStatement ps, ParameterTransformer parameterTransformer) {
        ConnectionInfo connectionInfo = new ConnectionInfo();
        connectionInfo.setDataSourceName("my-ds");

        ProxyConfig proxyConfig = ProxyConfig.Builder.create().parameterTransformer(parameterTransformer).build();

        return StatementProxyHandler.Builder.create()
                .statement(ps, StatementType.PREPARED)
                .query("my-query")
                .connectionInfo(connectionInfo)
                .proxyConnection(null)
                .proxyConfig(proxyConfig)
                .build();
    }
}
