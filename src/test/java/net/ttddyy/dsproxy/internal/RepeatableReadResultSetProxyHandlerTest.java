package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.ProxyConfig;
import net.ttddyy.dsproxy.ProxyJdbcObject;
import net.ttddyy.dsproxy.ResultSetProxyHandler;

import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.TestUtils;
import net.ttddyy.dsproxy.listener.CallCheckMethodListener;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RepeatableReadResultSetProxyHandlerTest {

    private static final int NUMBER_OF_COLUMNS = 3;
    private static final String COLUMN_1_LABEL = "FIRST";
    private static final String COLUMN_2_LABEL = "SECOND";
    private static final String COLUMN_3_LABEL = "third";
    private static final String COLUMN_1_VALUE = "result1";
    private static final Integer COLUMN_2_VALUE = 999;
    private static final Timestamp COLUMN_3_VALUE = new Timestamp(2312413L);

    @Test
    void nonCursorMethodsDelegate() throws Throwable {
        DataSource ds = TestUtils.getDataSourceWithData();
        try (Connection c = ds.getConnection(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery("select * from emp order by id")) {
            RepeatableReadResultSetProxyHandler handler = createProxyHandler(rs);
            assertThat(invoke(handler, "findColumn", new Class<?>[]{String.class}, "ID")).isEqualTo(1);
            assertThat(invoke(handler, "getFetchSize")).isEqualTo(rs.getFetchSize());
            invoke(handler, "getWarnings");
        } finally {
            TestUtils.shutdown(ds);
        }
    }

    @Test
    void positionMethodsFollowReplay() throws Throwable {
        DataSource ds = TestUtils.getDataSourceWithData();
        try (Connection c = ds.getConnection(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery("select * from emp order by id")) {
            RepeatableReadResultSetProxyHandler handler = createProxyHandler(rs);
            while (invokeNext(handler)) {
            }
            invokeBeforeFirst(handler);
            assertThat(invoke(handler, "isBeforeFirst")).isEqualTo(true);
            assertThat(invoke(handler, "getRow")).isEqualTo(0);
            assertThat(invokeNext(handler)).isTrue();
            assertThat(invoke(handler, "isFirst")).isEqualTo(true);
            assertThat(invoke(handler, "getRow")).isEqualTo(1);
            assertThat(invokeNext(handler)).isTrue();
            assertThat(invoke(handler, "isLast")).isEqualTo(true);
            assertThat(invoke(handler, "getRow")).isEqualTo(2);
            assertThat(invokeNext(handler)).isFalse();
            assertThat(invoke(handler, "isAfterLast")).isEqualTo(true);
            assertThat(invoke(handler, "getRow")).isEqualTo(0);
        } finally {
            TestUtils.shutdown(ds);
        }
    }

    @Test
    void positionMethodsDelegateOnFirstPass() throws Throwable {
        DataSource ds = TestUtils.getDataSourceWithData();
        try (Connection c = ds.getConnection(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery("select * from emp order by id")) {
            RepeatableReadResultSetProxyHandler handler = createProxyHandler(rs);
            assertThat(invokeNext(handler)).isTrue();
            assertThat(rs.getRow()).isEqualTo(1);
            assertThat(invoke(handler, "getRow")).isEqualTo(rs.getRow());
        } finally {
            TestUtils.shutdown(ds);
        }
    }

    @Test
    void wasNullAfterReplay() throws Throwable {
        DataSource ds = TestUtils.getDataSourceWithData();
        try (Connection c = ds.getConnection(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery("select id, cast(null as varchar(10)) as n from emp order by id")) {
            RepeatableReadResultSetProxyHandler handler = createProxyHandler(rs);
            while (invokeNext(handler)) {
                invoke(handler, "getObject", new Class<?>[]{int.class}, 2);
            }
            invokeBeforeFirst(handler);
            assertThat(invokeNext(handler)).isTrue();
            invoke(handler, "getObject", new Class<?>[]{int.class}, 2);
            assertThat(invoke(handler, "wasNull")).isEqualTo(true);
            invoke(handler, "getObject", new Class<?>[]{int.class}, 1);
            assertThat(invoke(handler, "wasNull")).isEqualTo(false);
        } finally {
            TestUtils.shutdown(ds);
        }
    }

    @Test
    void positionMethodsOnEmptyReplay() throws Throwable {
        DataSource ds = TestUtils.getDataSourceWithData();
        try (Connection c = ds.getConnection(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery("select * from emp where id = -1")) {
            RepeatableReadResultSetProxyHandler handler = createProxyHandler(rs);
            assertThat(invokeNext(handler)).isFalse();
            invokeBeforeFirst(handler);
            assertThat(invoke(handler, "isLast")).isEqualTo(false);
            assertThat(invoke(handler, "isFirst")).isEqualTo(false);
            assertThat(invoke(handler, "isBeforeFirst")).isEqualTo(false);
            assertThat(invoke(handler, "isAfterLast")).isEqualTo(false);
            assertThat(invoke(handler, "getRow")).isEqualTo(0);
        } finally {
            TestUtils.shutdown(ds);
        }
    }

    @Test
    void cursorMovesNotSupported() throws Throwable {
        RepeatableReadResultSetProxyHandler handler = createProxyHandler(exampleResultSet());
        assertThatThrownBy(() -> invoke(handler, "absolute", new Class<?>[]{int.class}, 1)).isInstanceOf(SQLFeatureNotSupportedException.class);
        assertThatThrownBy(() -> invoke(handler, "previous")).isInstanceOf(SQLFeatureNotSupportedException.class);
        assertThatThrownBy(() -> invoke(handler, "last")).isInstanceOf(SQLFeatureNotSupportedException.class);
    }

    @Test
    void updateMethodsNotSupported() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        RepeatableReadResultSetProxyHandler handler = createProxyHandler(resultSet);
        assertUpdatesNotSupported(handler);
        consumeResultSetAndCallBeforeFirst(resultSet, handler);
        invokeNext(handler);
        assertUpdatesNotSupported(handler);
    }

    private void assertUpdatesNotSupported(RepeatableReadResultSetProxyHandler handler) {
        assertThatThrownBy(() -> invoke(handler, "updateInt", new Class<?>[]{int.class, int.class}, 1, 5)).isInstanceOf(SQLFeatureNotSupportedException.class);
        assertThatThrownBy(() -> invoke(handler, "insertRow")).isInstanceOf(SQLFeatureNotSupportedException.class);
        assertThatThrownBy(() -> invoke(handler, "deleteRow")).isInstanceOf(SQLFeatureNotSupportedException.class);
    }

    private Object invoke(RepeatableReadResultSetProxyHandler handler, String name) throws Throwable {
        return invoke(handler, name, new Class<?>[0]);
    }

    private Object invoke(RepeatableReadResultSetProxyHandler handler, String name, Class<?>[] types, Object... args) throws Throwable {
        return handler.invoke(null, ResultSet.class.getMethod(name, types), args.length == 0 ? null : args);
    }

    @Test
    void getTargetReturnsTheResultSetFromTheTarget() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);

        Method getTarget = ProxyJdbcObject.class.getMethod("getTarget");

        Object result = resultSetProxyHandler.invoke(null, getTarget, null);

        assertThat(result).isSameAs(resultSet);
    }

    @Test
    void getResultSetMetaDataReturnsTheResultSetMetaDataFromTheTarget() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);

        Method getMetaData = ResultSet.class.getMethod("getMetaData");

        Object result = resultSetProxyHandler.invoke(null, getMetaData, null);

        assertThat(result).isSameAs(resultSet.getMetaData());
    }

    @Test
    void closeCallsCloseOnTheTarget() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);

        invokeClose(resultSetProxyHandler);

        verify(resultSet).close();
    }

    @Test
    void getColumnOnResultSetThatHasBeenConsumedTwiceThrowsException() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        final RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);

        consumeResultSetAndCallBeforeFirst(resultSet, resultSetProxyHandler);
        consumeResultSet(resultSet, resultSetProxyHandler);

        assertThatThrownBy(new ThrowableAssert.ThrowingCallable() {
            @Override
            public void call() throws Throwable {
                RepeatableReadResultSetProxyHandlerTest.this.invokeGetString(resultSetProxyHandler, 1);
            }
        }).isInstanceOf(SQLException.class).hasMessage("Result set exhausted. There were 2 result(s) only");
    }

    @Test
    void getColumnOnClosedResultSetThatHasBeenConsumedOnceThrowsException() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        final RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);

        consumeResultSetAndCallBeforeFirst(resultSet, resultSetProxyHandler);
        invokeClose(resultSetProxyHandler);

        assertThatThrownBy(new ThrowableAssert.ThrowingCallable() {
            @Override
            public void call() throws Throwable {
                RepeatableReadResultSetProxyHandlerTest.this.invokeGetString(resultSetProxyHandler, 1);
            }
        }).isInstanceOf(SQLException.class).hasMessage("Already closed");
    }

    @Test
    void nextOnUnconsumedResultSetThatHasMoreResultsDelegatesToTheTarget() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);
        when(resultSet.next()).thenReturn(true);

        boolean result = invokeNext(resultSetProxyHandler);

        assertThat(result).isTrue();
    }

    @Test
    void nextOnUnconsumedResultThatHasNoMoreResultsSetDelegatesToTheTarget() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);
        when(resultSet.next()).thenReturn(false);

        boolean result = invokeNext(resultSetProxyHandler);

        assertThat(result).isFalse();
    }

    @Test
    void getColumnByIndexOnUnconsumedResultSetThatHasMoreResultsDelegatesToTheTarget() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);
        when(resultSet.next()).thenReturn(true);
        invokeNext(resultSetProxyHandler);

        int columnIndex = 1;
        String columnValue = "result";
        when(resultSet.getString(columnIndex)).thenReturn(columnValue);

        String result = invokeGetString(resultSetProxyHandler, columnIndex);

        assertThat(result).isEqualTo(columnValue);
    }

    @Test
    void getColumnByLabelOnUnconsumedResultSetThatHasMoreResultsDelegatesToTheTarget() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);
        when(resultSet.next()).thenReturn(true);
        invokeNext(resultSetProxyHandler);

        when(resultSet.getString(COLUMN_1_LABEL)).thenReturn(COLUMN_1_VALUE);

        String result = invokeGetString(resultSetProxyHandler, COLUMN_1_LABEL);

        assertThat(result).isEqualTo(COLUMN_1_VALUE);
    }

    @Test
    void getColumnByIndexOnConsumedResultSetBeforeCallingNextThrowsSQLException() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        final RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);

        consumeResultSetAndCallBeforeFirst(resultSet, resultSetProxyHandler);

        assertThatThrownBy(new ThrowableAssert.ThrowingCallable() {
            @Override
            public void call() throws Throwable {
                RepeatableReadResultSetProxyHandlerTest.this.invokeGetString(resultSetProxyHandler, 1);
            }
        }).isInstanceOf(SQLException.class).hasMessage("Result set not advanced. Call next before any get method!");
    }

    @Test
    void getColumnByIndexOnConsumedResultSetThatHasMoreResultsReturnsTheResultThatTheTargetDidTheFirstTime() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);

        consumeResultSetAndCallBeforeFirst(resultSet, resultSetProxyHandler);
        invokeNext(resultSetProxyHandler);

        String result = invokeGetString(resultSetProxyHandler, 1);

        assertThat(result).isEqualTo(COLUMN_1_VALUE);
    }

    @Test
    void getColumnByNotExplicitelyConsumedIndexOnConsumedResultSetThatHasMoreResultsReturnsTheResultThatTheTargetDidTheFirstTime() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);

        when(resultSet.next()).thenReturn(true, true, false);

        when(resultSet.getObject(1)).thenReturn(COLUMN_1_VALUE);

        assertThat(invokeNext(resultSetProxyHandler)).isTrue();

        invokeBeforeFirst(resultSetProxyHandler);
        invokeNext(resultSetProxyHandler);

        String result = invokeGetString(resultSetProxyHandler, 1);

        assertThat(result).isEqualTo(COLUMN_1_VALUE);
    }

    @Test
    void getColumnByLabelOnConsumedResultSetThatHasMoreResultsReturnsTheResultThatTheTargetDidTheFirstTime() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);

        consumeResultSetAndCallBeforeFirst(resultSet, resultSetProxyHandler);
        invokeNext(resultSetProxyHandler);

        String result = invokeGetString(resultSetProxyHandler, COLUMN_1_LABEL);

        assertThat(result).isEqualTo(COLUMN_1_VALUE);
    }

    @Test
    void getColumnByLabelOnConsumedResultSetWithUnknownLabelThrowsIllegalArgumentException() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        final RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);

        consumeResultSetAndCallBeforeFirst(resultSet, resultSetProxyHandler);
        invokeNext(resultSetProxyHandler);

        assertThatThrownBy(new ThrowableAssert.ThrowingCallable() {
            @Override
            public void call() throws Throwable {
                invokeGetString(resultSetProxyHandler, "bad");
            }
        }).isInstanceOf(SQLException.class).hasMessage("Unknown column name 'bad'");
    }

    private RepeatableReadResultSetProxyHandler createProxyHandler(ResultSet resultSet) {
        RepeatableReadResultSetProxyHandlerFactory factory = new RepeatableReadResultSetProxyHandlerFactory();
        return (RepeatableReadResultSetProxyHandler) factory.create(resultSet, List.of(), false, new ConnectionInfo(), mock(Statement.class), ProxyConfig.Builder.create().build());
    }

    private void consumeResultSetAndCallBeforeFirst(ResultSet resultSet, RepeatableReadResultSetProxyHandler resultSetProxyHandler) throws Throwable {
        consumeResultSet(resultSet, resultSetProxyHandler);
        invokeBeforeFirst(resultSetProxyHandler);
    }

    private void consumeResultSet(ResultSet resultSet, RepeatableReadResultSetProxyHandler resultSetProxyHandler) throws Throwable {
        when(resultSet.next()).thenReturn(true, true, false);

        when(resultSet.getString(1)).thenReturn(COLUMN_1_VALUE);
        when(resultSet.getInt(2)).thenReturn(COLUMN_2_VALUE);
        when(resultSet.getTimestamp(3)).thenReturn(COLUMN_3_VALUE);
        when(resultSet.getObject(1)).thenReturn(COLUMN_1_VALUE);
        when(resultSet.getObject(2)).thenReturn(COLUMN_2_VALUE);
        when(resultSet.getObject(3)).thenReturn(COLUMN_3_VALUE);

        when(resultSet.getString(COLUMN_1_LABEL)).thenReturn(COLUMN_1_VALUE);
        when(resultSet.getInt(COLUMN_2_LABEL)).thenReturn(COLUMN_2_VALUE);
        when(resultSet.getTimestamp(COLUMN_3_LABEL)).thenReturn(COLUMN_3_VALUE);
        when(resultSet.getObject(COLUMN_1_LABEL)).thenReturn(COLUMN_1_VALUE);
        when(resultSet.getObject(COLUMN_2_LABEL)).thenReturn(COLUMN_2_VALUE);
        when(resultSet.getObject(COLUMN_3_LABEL)).thenReturn(COLUMN_3_VALUE);

        assertThat(invokeNext(resultSetProxyHandler)).isTrue();
        assertThat(invokeGetString(resultSetProxyHandler, COLUMN_1_LABEL)).isEqualTo(COLUMN_1_VALUE);
        assertThat(invokeGetInt(resultSetProxyHandler, 2)).isEqualTo(COLUMN_2_VALUE);
        assertThat(invokeGetTimestamp(resultSetProxyHandler, COLUMN_3_LABEL)).isEqualTo(COLUMN_3_VALUE);

        assertThat(invokeNext(resultSetProxyHandler)).isTrue();
        assertThat(invokeGetString(resultSetProxyHandler, 1)).isEqualTo(COLUMN_1_VALUE);
        assertThat(invokeGetInt(resultSetProxyHandler, COLUMN_2_LABEL)).isEqualTo(COLUMN_2_VALUE);
        assertThat(invokeGetTimestamp(resultSetProxyHandler, 3)).isEqualTo(COLUMN_3_VALUE);

        assertThat(invokeNext(resultSetProxyHandler)).isFalse();
    }

    private void invokeClose(RepeatableReadResultSetProxyHandler resultSetProxyHandler) throws Throwable {
        Method next = ResultSet.class.getMethod("close");
        resultSetProxyHandler.invoke(null, next, null);
    }

    private void invokeBeforeFirst(RepeatableReadResultSetProxyHandler resultSetProxyHandler) throws Throwable {
        Method beforeFirst = ResultSet.class.getMethod("beforeFirst");
        resultSetProxyHandler.invoke(null, beforeFirst, null);
    }

    private boolean invokeNext(RepeatableReadResultSetProxyHandler resultSetProxyHandler) throws Throwable {
        Method next = ResultSet.class.getMethod("next");
        return (Boolean) resultSetProxyHandler.invoke(null, next, null);
    }

    private boolean invokeWasNull(RepeatableReadResultSetProxyHandler resultSetProxyHandler) throws Throwable {
        Method next = ResultSet.class.getMethod("wasNull");
        return (Boolean) resultSetProxyHandler.invoke(null, next, null);
    }

    private String invokeGetString(RepeatableReadResultSetProxyHandler resultSetProxyHandler, int columnIndex) throws Throwable {
        Method getString = ResultSet.class.getMethod("getString", int.class);
        return (String) resultSetProxyHandler.invoke(null, getString, new Object[]{columnIndex});
    }

    private int invokeGetInt(RepeatableReadResultSetProxyHandler resultSetProxyHandler, int columnIndex) throws Throwable {
        Method getInt = ResultSet.class.getMethod("getInt", int.class);
        return (Integer) resultSetProxyHandler.invoke(null, getInt, new Object[]{columnIndex});
    }

    private long invokeGetLong(RepeatableReadResultSetProxyHandler resultSetProxyHandler, int columnIndex) throws Throwable {
        Method getInt = ResultSet.class.getMethod("getLong", int.class);
        return (Long) resultSetProxyHandler.invoke(null, getInt, new Object[]{columnIndex});
    }

    private Timestamp invokeGetTimestamp(RepeatableReadResultSetProxyHandler resultSetProxyHandler, int columnIndex) throws Throwable {
        Method getTimestamp = ResultSet.class.getMethod("getTimestamp", int.class);
        return (Timestamp) resultSetProxyHandler.invoke(null, getTimestamp, new Object[]{columnIndex});
    }

    private String invokeGetString(RepeatableReadResultSetProxyHandler resultSetProxyHandler, String columnLabel) throws Throwable {
        Method getString = ResultSet.class.getMethod("getString", String.class);
        return (String) resultSetProxyHandler.invoke(null, getString, new Object[]{columnLabel});
    }

    private int invokeGetInt(RepeatableReadResultSetProxyHandler resultSetProxyHandler, String columnLabel) throws Throwable {
        Method getInt = ResultSet.class.getMethod("getInt", String.class);
        return (Integer) resultSetProxyHandler.invoke(null, getInt, new Object[]{columnLabel});
    }

    private Timestamp invokeGetTimestamp(RepeatableReadResultSetProxyHandler resultSetProxyHandler, String columnLabel) throws Throwable {
        Method getTimestamp = ResultSet.class.getMethod("getTimestamp", String.class);
        return (Timestamp) resultSetProxyHandler.invoke(null, getTimestamp, new Object[]{columnLabel});
    }

    private ResultSet exampleResultSet() throws SQLException {
        ResultSet resultSet = mock(ResultSet.class);
        ResultSetMetaData resultSetMetaData = exampleResultSetMetaData();
        when(resultSet.getMetaData()).thenReturn(resultSetMetaData);
        return resultSet;
    }

    private ResultSetMetaData exampleResultSetMetaData() throws SQLException {
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(metaData.getColumnCount()).thenReturn(NUMBER_OF_COLUMNS);
        when(metaData.getColumnLabel(1)).thenReturn(COLUMN_1_LABEL);
        when(metaData.getColumnLabel(2)).thenReturn(COLUMN_2_LABEL);
        when(metaData.getColumnLabel(3)).thenReturn(COLUMN_3_LABEL);
        return metaData;
    }

    @Test
    void testToString() throws Throwable {

        ResultSet rs = exampleResultSet();
        RepeatableReadResultSetProxyHandler handler = createProxyHandler(rs);

        when(rs.toString()).thenReturn("my rs");

        Method method = Object.class.getMethod("toString");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isInstanceOf(String.class).isEqualTo(rs.getClass().getSimpleName() + " [my rs]");
    }

    @Test
    void testHashCode() throws Throwable {
        ResultSet rs = exampleResultSet();
        RepeatableReadResultSetProxyHandler handler = createProxyHandler(rs);

        Method method = Object.class.getMethod("hashCode");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isInstanceOf(Integer.class).isEqualTo(rs.hashCode());
    }

    @Test
    void equals() throws Throwable {
        ResultSet rs = exampleResultSet();
        RepeatableReadResultSetProxyHandler handler = createProxyHandler(rs);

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
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(rs.getMetaData()).thenReturn(metaData);
        ConnectionInfo connectionInfo = new ConnectionInfo();

        RepeatableReadResultSetProxyHandlerFactory factory = new RepeatableReadResultSetProxyHandlerFactory();
        RepeatableReadResultSetProxyHandler handler = (RepeatableReadResultSetProxyHandler) factory.create(rs, List.of(), false, connectionInfo, mock(Statement.class), proxyConfig);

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
    void wasNullIsSupportedBeforeRepeatedRead() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);

        when(resultSet.next()).thenReturn(true);

        assertThat(invokeNext(resultSetProxyHandler)).isTrue();

        invokeGetString(resultSetProxyHandler, 1);
        when(resultSet.wasNull()).thenReturn(true);
        assertThat(invokeWasNull(resultSetProxyHandler)).isTrue();

        invokeGetString(resultSetProxyHandler, 2);
        when(resultSet.wasNull()).thenReturn(false);
        assertThat(invokeWasNull(resultSetProxyHandler)).isFalse();
    }

    @Test
    void wasNullIsSupportedAfterRepeatedRead() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);

        when(resultSet.next()).thenReturn(true);
        when(resultSet.getObject(1)).thenReturn(null);
        when(resultSet.getObject(2)).thenReturn("foo");

        assertThat(invokeNext(resultSetProxyHandler)).isTrue();

        invokeBeforeFirst(resultSetProxyHandler);
        invokeNext(resultSetProxyHandler);

        invokeGetString(resultSetProxyHandler, 1);
        assertThat(invokeWasNull(resultSetProxyHandler)).isTrue();

        invokeGetString(resultSetProxyHandler, 2);
        assertThat(invokeWasNull(resultSetProxyHandler)).isFalse();
    }

    @Test
    void getIntThenGetLong() throws Throwable {
        ResultSet resultSet = exampleResultSet();
        RepeatableReadResultSetProxyHandler resultSetProxyHandler = createProxyHandler(resultSet);

        when(resultSet.next()).thenReturn(true);

        when(resultSet.getObject(1)).thenReturn(5);

        assertThat(invokeNext(resultSetProxyHandler)).isTrue();

        invokeBeforeFirst(resultSetProxyHandler);
        invokeNext(resultSetProxyHandler);

        long result = invokeGetLong(resultSetProxyHandler, 1);

        assertThat(result).isEqualTo(5L);
    }

    @Test
    void proxyConfig() throws Throwable {
        ResultSet rs = exampleResultSet();
        ProxyConfig proxyConfig = ProxyConfig.Builder.create().build();
        RepeatableReadResultSetProxyHandlerFactory factory = new RepeatableReadResultSetProxyHandlerFactory();
        RepeatableReadResultSetProxyHandler handler = (RepeatableReadResultSetProxyHandler) factory.create(rs, List.of(), false, null, mock(Statement.class), proxyConfig);
        Method method = ProxyJdbcObject.class.getMethod("getProxyConfig");
        Object result = handler.invoke(null, method, null);
        assertThat(result).isSameAs(proxyConfig);
    }

    @Test
    void getStatementReturnsProxyStatement() throws Throwable {
        ResultSet rs = exampleResultSet();
        Statement proxyStatement = mock(Statement.class);
        ResultSetProxyHandler handler = new RepeatableReadResultSetProxyHandlerFactory().create(rs, List.of(), false, new ConnectionInfo(), proxyStatement, ProxyConfig.Builder.create().build());

        Object result = handler.invoke(null, ResultSet.class.getMethod("getStatement"), null);

        assertThat(result).isSameAs(proxyStatement);
        verify(rs).getStatement();  // original still consulted
    }

    @Test
    void getStatementPropagatesDriverException() throws Throwable {
        ResultSet rs = exampleResultSet();
        when(rs.getStatement()).thenThrow(new SQLException("closed"));
        ResultSetProxyHandler handler = new RepeatableReadResultSetProxyHandlerFactory().create(rs, List.of(), false, new ConnectionInfo(), mock(Statement.class), ProxyConfig.Builder.create().build());

        assertThatThrownBy(() -> handler.invoke(null, ResultSet.class.getMethod("getStatement"), null))
                .isInstanceOf(SQLException.class).hasMessage("closed");
    }

    @Test
    void builderRequiresProxyStatement() throws Throwable {
        RepeatableReadResultSetProxyHandler.Builder builder = RepeatableReadResultSetProxyHandler.Builder.create()
                .resultSet(exampleResultSet())
                .connectionInfo(new ConnectionInfo())
                .proxyConfig(ProxyConfig.Builder.create().build());

        assertThatThrownBy(builder::build).isInstanceOf(NullPointerException.class).hasMessageContaining("proxyStatement");
    }

}
