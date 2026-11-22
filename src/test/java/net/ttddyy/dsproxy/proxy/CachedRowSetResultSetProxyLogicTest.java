package net.ttddyy.dsproxy.proxy;

import java.util.List;
import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.TestUtils;
import net.ttddyy.dsproxy.listener.CallCheckMethodListener;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// TODO: currently this is copy of RepeatableReadResultSetProxyLogicTest. Need refactoring.
class CachedRowSetResultSetProxyLogicTest {

    private static final String COLUMN_1_LABEL = "id";
    private static final String COLUMN_2_LABEL = "name";
    private static final Integer COLUMN_1_ROW_1_VALUE = 1;
    private static final String COLUMN_2_ROW_1_VALUE = "foo";
    private static final Integer COLUMN_1_ROW_2_VALUE = 2;
    private static final String COLUMN_2_ROW_2_VALUE = "bar";

    private DataSource jdbcDataSource;

    @BeforeEach
    void setUp() throws Exception {
        this.jdbcDataSource = TestUtils.getDataSourceWithData();
    }

    @AfterEach
    void tearDown() throws Exception {
        TestUtils.shutdown(this.jdbcDataSource);
    }

    @Test
    void unsupportedMethodsThrowUnsupportedOperationException() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        final CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(resultSet);

        final Method getCursorName = ResultSet.class.getMethod("getCursorName");

        assertThatThrownBy(new ThrowableAssert.ThrowingCallable() {
            @Override
            public void call() throws Throwable {
                resultSetProxyLogic.invoke(null, getCursorName, null);
            }
        }).isInstanceOf(SQLException.class);
    }

    @Test
    void getTargetReturnsTheResultSetFromTheTarget() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(resultSet);

        Method getTarget = ProxyJdbcObject.class.getMethod("getTarget");

        Object result = resultSetProxyLogic.invoke(null, getTarget, null);

        assertThat(result).isSameAs(resultSet);
    }

    @Test
    void getResultSetMetaDataReturnsTheResultSetMetaDataFromTheTarget() throws Throwable {
        ResultSet originalResultSet = exampleResultSet();
        ResultSetMetaData originalMetaData = originalResultSet.getMetaData();
        CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(originalResultSet);

        Method getMetaData = ResultSet.class.getMethod("getMetaData");
        Object result = resultSetProxyLogic.invoke(null, getMetaData, null);

        assertThat(result).isInstanceOf(ResultSetMetaData.class);
        ResultSetMetaData metaData = (ResultSetMetaData) result;
        assertThat(metaData.getColumnCount()).isEqualTo(originalMetaData.getColumnCount());
    }

    @Test
    void closeCallsCloseOnTheTarget() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(resultSet);

        invokeClose(resultSetProxyLogic);
    }

    @Test
    void getColumnOnResultSetThatHasBeenConsumedTwiceThrowsException() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        final CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(resultSet);

        consumeResultSetAndCallBeforeFirst(resultSetProxyLogic);
        consumeResultSet(resultSetProxyLogic);

        assertThatThrownBy(new ThrowableAssert.ThrowingCallable() {
            @Override
            public void call() throws Throwable {
                CachedRowSetResultSetProxyLogicTest.this.invokeGetString(resultSetProxyLogic, 1);
            }
        }).isInstanceOf(SQLException.class);
    }

    @Test
    void getColumnOnClosedResultSetThatHasBeenConsumedOnceThrowsException() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        final CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(resultSet);

        consumeResultSetAndCallBeforeFirst(resultSetProxyLogic);
        invokeClose(resultSetProxyLogic);

        assertThatThrownBy(new ThrowableAssert.ThrowingCallable() {
            @Override
            public void call() throws Throwable {
                CachedRowSetResultSetProxyLogicTest.this.invokeGetString(resultSetProxyLogic, 1);
            }
        }).isInstanceOf(SQLException.class);
    }

    @Test
    void nextOnUnconsumedResultSetThatHasMoreResultsDelegatesToTheTarget() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(resultSet);

        boolean result = invokeNext(resultSetProxyLogic);

        assertThat(result).isTrue();
    }

    @Test
    void nextOnUnconsumedResultThatHasNoMoreResultsSetDelegatesToTheTarget() throws Throwable {
        Connection connection = this.jdbcDataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet resultSet = statement.executeQuery("select * from emp where id = 1000");

        CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(resultSet);

        boolean result = invokeNext(resultSetProxyLogic);

        assertThat(result).isFalse();
    }

    @Test
    void getColumnByIndexOnUnconsumedResultSetThatHasMoreResultsDelegatesToTheTarget() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(resultSet);
        invokeNext(resultSetProxyLogic);

        Integer result = invokeGetInt(resultSetProxyLogic, 1);

        assertThat(result).isEqualTo(COLUMN_1_ROW_1_VALUE);
    }

    @Test
    void getColumnByLabelOnUnconsumedResultSetThatHasMoreResultsDelegatesToTheTarget() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(resultSet);
        invokeNext(resultSetProxyLogic);

        Integer result = invokeGetInt(resultSetProxyLogic, COLUMN_1_LABEL);

        assertThat(result).isEqualTo(COLUMN_1_ROW_1_VALUE);
    }

    @Test
    void getColumnByIndexOnConsumedResultSetBeforeCallingNextThrowsSQLException() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        final CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(resultSet);

        consumeResultSetAndCallBeforeFirst(resultSetProxyLogic);

        assertThatThrownBy(new ThrowableAssert.ThrowingCallable() {
            @Override
            public void call() throws Throwable {
                CachedRowSetResultSetProxyLogicTest.this.invokeGetString(resultSetProxyLogic, 1);
            }
        }).isInstanceOf(SQLException.class);
    }

    @Test
    void getColumnByIndexOnConsumedResultSetThatHasMoreResultsReturnsTheResultThatTheTargetDidTheFirstTime() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(resultSet);

        consumeResultSetAndCallBeforeFirst(resultSetProxyLogic);
        invokeNext(resultSetProxyLogic);

        Integer result = invokeGetInt(resultSetProxyLogic, 1);

        assertThat(result).isEqualTo(COLUMN_1_ROW_1_VALUE);
    }

    @Test
    void getColumnByNotExplicitelyConsumedIndexOnConsumedResultSetThatHasMoreResultsReturnsTheResultThatTheTargetDidTheFirstTime() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(resultSet);

        assertThat(invokeNext(resultSetProxyLogic)).isTrue();

        invokeBeforeFirst(resultSetProxyLogic);
        invokeNext(resultSetProxyLogic);

        Integer result = invokeGetInt(resultSetProxyLogic, 1);

        assertThat(result).isEqualTo(COLUMN_1_ROW_1_VALUE);
    }

    @Test
    void getColumnByLabelOnConsumedResultSetThatHasMoreResultsReturnsTheResultThatTheTargetDidTheFirstTime() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(resultSet);

        consumeResultSetAndCallBeforeFirst(resultSetProxyLogic);
        invokeNext(resultSetProxyLogic);

        Integer result = invokeGetInt(resultSetProxyLogic, COLUMN_1_LABEL);

        assertThat(result).isEqualTo(COLUMN_1_ROW_1_VALUE);
    }

    @Test
    void getColumnByLabelOnConsumedResultSetWithUnknownLabelThrowsIllegalArgumentException() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        final CachedRowSetResultSetProxyLogic resultSetProxyLogic = createProxyLogic(resultSet);

        consumeResultSetAndCallBeforeFirst(resultSetProxyLogic);
        invokeNext(resultSetProxyLogic);

        assertThatThrownBy(new ThrowableAssert.ThrowingCallable() {
            @Override
            public void call() throws Throwable {
                invokeGetString(resultSetProxyLogic, "bad");
            }
        }).isInstanceOf(SQLException.class);
    }

    private CachedRowSetResultSetProxyLogic createProxyLogic(ResultSet resultSet) {
        CachedRowSetResultSetProxyLogicFactory factory = new CachedRowSetResultSetProxyLogicFactory();
        return (CachedRowSetResultSetProxyLogic) factory.create(resultSet, List.of(), false, new ConnectionInfo(), ProxyConfig.Builder.create().build());
    }

    private void consumeResultSetAndCallBeforeFirst(CachedRowSetResultSetProxyLogic resultSetProxyLogic) throws Throwable {
        consumeResultSet(resultSetProxyLogic);
        invokeBeforeFirst(resultSetProxyLogic);
    }

    private void consumeResultSet(CachedRowSetResultSetProxyLogic resultSetProxyLogic) throws Throwable {
        assertThat(invokeNext(resultSetProxyLogic)).isTrue();
        assertThat(invokeGetInt(resultSetProxyLogic, COLUMN_1_LABEL)).isEqualTo(COLUMN_1_ROW_1_VALUE);
        assertThat(invokeGetString(resultSetProxyLogic, 2)).isEqualTo(COLUMN_2_ROW_1_VALUE);

        assertThat(invokeNext(resultSetProxyLogic)).isTrue();
        assertThat(invokeGetInt(resultSetProxyLogic, 1)).isEqualTo(COLUMN_1_ROW_2_VALUE);
        assertThat(invokeGetString(resultSetProxyLogic, COLUMN_2_LABEL)).isEqualTo(COLUMN_2_ROW_2_VALUE);

        assertThat(invokeNext(resultSetProxyLogic)).isFalse();
    }

    private void invokeClose(CachedRowSetResultSetProxyLogic resultSetProxyLogic) throws Throwable {
        Method next = ResultSet.class.getMethod("close");
        resultSetProxyLogic.invoke(null, next, null);
    }

    private void invokeBeforeFirst(CachedRowSetResultSetProxyLogic resultSetProxyLogic) throws Throwable {
        Method beforeFirst = ResultSet.class.getMethod("beforeFirst");
        resultSetProxyLogic.invoke(null, beforeFirst, null);
    }

    private boolean invokeNext(CachedRowSetResultSetProxyLogic resultSetProxyLogic) throws Throwable {
        Method next = ResultSet.class.getMethod("next");
        return (Boolean) resultSetProxyLogic.invoke(null, next, null);
    }

    private String invokeGetString(CachedRowSetResultSetProxyLogic resultSetProxyLogic, int columnIndex) throws Throwable {
        Method getString = ResultSet.class.getMethod("getString", int.class);
        return (String) resultSetProxyLogic.invoke(null, getString, new Object[]{columnIndex});
    }

    private int invokeGetInt(CachedRowSetResultSetProxyLogic resultSetProxyLogic, int columnIndex) throws Throwable {
        Method getInt = ResultSet.class.getMethod("getInt", int.class);
        return (Integer) resultSetProxyLogic.invoke(null, getInt, new Object[]{columnIndex});
    }

    private String invokeGetString(CachedRowSetResultSetProxyLogic resultSetProxyLogic, String columnLabel) throws Throwable {
        Method getString = ResultSet.class.getMethod("getString", String.class);
        return (String) resultSetProxyLogic.invoke(null, getString, new Object[]{columnLabel});
    }

    private int invokeGetInt(CachedRowSetResultSetProxyLogic resultSetProxyLogic, String columnLabel) throws Throwable {
        Method getInt = ResultSet.class.getMethod("getInt", String.class);
        return (Integer) resultSetProxyLogic.invoke(null, getInt, new Object[]{columnLabel});
    }

    private ResultSet exampleResultSet() throws SQLException {
        Connection connection = this.jdbcDataSource.getConnection();
        Statement statement = connection.createStatement();
        return statement.executeQuery("select * from emp");
    }


    @Test
    void testToString() throws Throwable {

        ResultSet rs = exampleResultSet();
        CachedRowSetResultSetProxyLogic logic = createProxyLogic(rs);

        Method method = Object.class.getMethod("toString");
        Object result = logic.invoke(null, method, null);

        assertThat(result).isInstanceOf(String.class)
                .asString().contains(rs.getClass().getSimpleName()).contains("[").contains("]");
    }

    @Test
    void testHashCode() throws Throwable {
        ResultSet rs = exampleResultSet();
        CachedRowSetResultSetProxyLogic logic = createProxyLogic(rs);

        Method method = Object.class.getMethod("hashCode");
        Object result = logic.invoke(null, method, null);

        assertThat(result).isInstanceOf(Integer.class).isEqualTo(rs.hashCode());
    }

    @Test
    void equals() throws Throwable {
        ResultSet rs = exampleResultSet();
        CachedRowSetResultSetProxyLogic logic = createProxyLogic(rs);

        Method method = Object.class.getMethod("equals", Object.class);

        // equals(null)
        Object result = logic.invoke(null, method, new Object[]{null});
        assertThat(result).isEqualTo(false);

        // equals(true)
        result = logic.invoke(null, method, new Object[]{rs});
        assertThat(result).isEqualTo(true);
    }

    @Test
    void methodExecutionListener() throws Throwable {
        CallCheckMethodListener listener = new CallCheckMethodListener();
        ProxyConfig proxyConfig = ProxyConfig.Builder.create().listener(listener).build();
        ResultSet rs = mock(ResultSet.class);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(rs.getMetaData()).thenReturn(metaData);
        ConnectionInfo connectionInfo = new ConnectionInfo();

        CachedRowSetResultSetProxyLogicFactory factory = new CachedRowSetResultSetProxyLogicFactory();
        CachedRowSetResultSetProxyLogic logic = (CachedRowSetResultSetProxyLogic) factory.create(rs, List.of(), false, connectionInfo, proxyConfig);

        Method method = ResultSet.class.getMethod("close");
        logic.invoke(null, method, new Object[]{});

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
        ResultSet rs = exampleResultSet();
        ProxyConfig proxyConfig = ProxyConfig.Builder.create().build();
        CachedRowSetResultSetProxyLogicFactory factory = new CachedRowSetResultSetProxyLogicFactory();
        CachedRowSetResultSetProxyLogic logic = (CachedRowSetResultSetProxyLogic) factory.create(rs, List.of(), false, null, proxyConfig);
        Method method = ProxyJdbcObject.class.getMethod("getProxyConfig");
        Object result = logic.invoke(null, method, null);
        assertThat(result).isSameAs(proxyConfig);
    }

}
