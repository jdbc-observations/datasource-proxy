package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.ParameterSetOperation;
import net.ttddyy.dsproxy.ProxyConfig;
import net.ttddyy.dsproxy.ProxyJdbcObject;

import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import net.ttddyy.dsproxy.ConnectionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.StatementType;
import net.ttddyy.dsproxy.listener.CallCheckMethodListener;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.InputStream;
import java.io.Reader;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.net.URL;
import java.sql.Array;
import java.sql.Blob;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.Date;
import java.sql.Ref;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Time;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TODO: cleanup/refactoring
 *
 * @author Tadaya Tsuyukubo
 */
class StatementProxyHandlerForCallableStatementMockTest {
    private static final String DS_NAME = "myDS";

    @Test
    void executeWithNoParam() throws Throwable {
        final String query = "{call procedure_name}";

        CallableStatement stat = mock(CallableStatement.class);
        ProxyDataSourceListener listener = mock(ProxyDataSourceListener.class);

        when(stat.execute()).thenReturn(true);

        StatementProxyHandler handler = getProxyHandler(stat, query, listener, null);

        Method method = CallableStatement.class.getMethod("execute");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isEqualTo(Boolean.TRUE);
        verifyListenerWithNoParam(listener, "execute", query);
    }

    @Test
    void executeWithParamByPosition() throws Throwable {
        final String query = "{call procedure_name}";

        CallableStatement stat = mock(CallableStatement.class);
        ProxyDataSourceListener listener = mock(ProxyDataSourceListener.class);

        when(stat.execute()).thenReturn(true);

        StatementProxyHandler handler = getProxyHandler(stat, query, listener, null);

        setParameterByPosition(handler);
        Method method = CallableStatement.class.getMethod("execute");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isEqualTo(Boolean.TRUE);
        verifyParametersByPosition(stat);

        verifyListenerWithParamByPosition(listener, "execute", query);
    }

    @Test
    void executeWithParamByName() throws Throwable {
        final String query = "{call procedure_name}";

        CallableStatement stat = mock(CallableStatement.class);
        ProxyDataSourceListener listener = mock(ProxyDataSourceListener.class);

        when(stat.execute()).thenReturn(true);

        StatementProxyHandler handler = getProxyHandler(stat, query, listener, null);

        setParameterByName(handler);
        Method method = CallableStatement.class.getMethod("execute");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isEqualTo(true);
        verifyParametersByName(stat);

        verifyListenerWithParamByName(listener, "execute", query);
    }

    @Test
    void executeUpdateWithNoParam() throws Throwable {
        final String query = "{call procedure_name}";

        CallableStatement stat = mock(CallableStatement.class);
        ProxyDataSourceListener listener = mock(ProxyDataSourceListener.class);

        when(stat.executeUpdate()).thenReturn(100);

        StatementProxyHandler handler = getProxyHandler(stat, query, listener, null);

        Method method = CallableStatement.class.getMethod("executeUpdate");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isEqualTo(100);
        verifyListenerWithNoParam(listener, "executeUpdate", query);
    }

    @Test
    void executeUpdateWithParamByPosition() throws Throwable {
        final String query = "{call procedure_name}";

        CallableStatement stat = mock(CallableStatement.class);
        ProxyDataSourceListener listener = mock(ProxyDataSourceListener.class);

        when(stat.executeUpdate()).thenReturn(100);

        StatementProxyHandler handler = getProxyHandler(stat, query, listener, null);

        setParameterByPosition(handler);
        Method method = CallableStatement.class.getMethod("executeUpdate");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isEqualTo(100);
        verifyParametersByPosition(stat);

        verifyListenerWithParamByPosition(listener, "executeUpdate", query);
    }

    @Test
    void executeUpdateWithParamByName() throws Throwable {
        final String query = "{call procedure_name}";

        CallableStatement stat = mock(CallableStatement.class);
        ProxyDataSourceListener listener = mock(ProxyDataSourceListener.class);

        when(stat.executeUpdate()).thenReturn(100);

        StatementProxyHandler handler = getProxyHandler(stat, query, listener, null);

        setParameterByName(handler);
        Method method = CallableStatement.class.getMethod("executeUpdate");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isEqualTo(100);
        verifyParametersByName(stat);

        verifyListenerWithParamByName(listener, "executeUpdate", query);
    }

    @Test
    void executeQueryWithNoParam() throws Throwable {
        final String query = "{call procedure_name}";

        CallableStatement stat = mock(CallableStatement.class);
        ProxyDataSourceListener listener = mock(ProxyDataSourceListener.class);

        ResultSet mockResultSet = mock(ResultSet.class);
        when(stat.executeQuery()).thenReturn(mockResultSet);

        StatementProxyHandler handler = getProxyHandler(stat, query, listener, null);
        Method method = CallableStatement.class.getMethod("executeQuery");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isEqualTo(mockResultSet);
        verifyListenerWithNoParam(listener, "executeQuery", query);
    }

    @Test
    void executeQueryWithParamByPosition() throws Throwable {
        final String query = "{call procedure_name}";

        CallableStatement stat = mock(CallableStatement.class);
        ProxyDataSourceListener listener = mock(ProxyDataSourceListener.class);

        ResultSet mockResultSet = mock(ResultSet.class);
        when(stat.executeQuery()).thenReturn(mockResultSet);

        StatementProxyHandler handler = getProxyHandler(stat, query, listener, null);
        setParameterByPosition(handler);
        Method method = CallableStatement.class.getMethod("executeQuery");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isEqualTo(mockResultSet);
        verifyParametersByPosition(stat);

        verifyListenerWithParamByPosition(listener, "executeQuery", query);
    }

    @Test
    void executeQueryWithParamByName() throws Throwable {
        final String query = "{call procedure_name}";

        CallableStatement stat = mock(CallableStatement.class);
        ProxyDataSourceListener listener = mock(ProxyDataSourceListener.class);

        ResultSet mockResultSet = mock(ResultSet.class);
        when(stat.executeQuery()).thenReturn(mockResultSet);

        StatementProxyHandler handler = getProxyHandler(stat, query, listener, null);

        setParameterByName(handler);
        Method method = CallableStatement.class.getMethod("executeQuery");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isEqualTo(mockResultSet);
        verifyParametersByName(stat);

        verifyListenerWithParamByName(listener, "executeQuery", query);
    }

    @Test
    @SuppressWarnings("unchecked")
    void executeBatch() throws Throwable {
        final String query = "{call procedure_a}";

        CallableStatement stat = mock(CallableStatement.class);
        ProxyDataSourceListener listener = mock(ProxyDataSourceListener.class);

        StatementProxyHandler handler = getProxyHandler(stat, query, listener, null);

        Method setString = CallableStatement.class.getMethod("setString", int.class, String.class);
        Method setInt = CallableStatement.class.getMethod("setInt", int.class, int.class);
        Method addBatch = CallableStatement.class.getMethod("addBatch");
        Method executeBatch = CallableStatement.class.getMethod("executeBatch");

        handler.invoke(null, setString, new Object[]{1, "foo"});
        handler.invoke(null, setInt, new Object[]{2, 10});
        handler.invoke(null, addBatch, null);

        handler.invoke(null, setString, new Object[]{1, "bar"});
        handler.invoke(null, setInt, new Object[]{2, 20});
        handler.invoke(null, addBatch, null);

        handler.invoke(null, setString, new Object[]{1, "baz"});
        handler.invoke(null, setInt, new Object[]{2, 30});
        handler.invoke(null, addBatch, null);


        handler.invoke(null, executeBatch, null);

        Map<String, Object> expectedArgs1 = new LinkedHashMap<>();
        expectedArgs1.put("1", "foo");
        expectedArgs1.put("2", 10);

        Map<String, Object> expectedArgs2 = new LinkedHashMap<>();
        expectedArgs2.put("1", "bar");
        expectedArgs2.put("2", 20);

        Map<String, Object> expectedArgs3 = new LinkedHashMap<>();
        expectedArgs3.put("1", "baz");
        expectedArgs3.put("2", 30);


        MockTestUtils.verifyListenerForBatch(listener, DS_NAME, query, expectedArgs1, expectedArgs2, expectedArgs3);
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchWithClearBatch() throws Throwable {
        final String query = "{call procedure_a}";

        CallableStatement stat = mock(CallableStatement.class);
        ProxyDataSourceListener listener = mock(ProxyDataSourceListener.class);

        StatementProxyHandler handler = getProxyHandler(stat, query, listener, null);

        Method setString = CallableStatement.class.getMethod("setString", int.class, String.class);
        Method setInt = CallableStatement.class.getMethod("setInt", int.class, int.class);
        Method addBatch = CallableStatement.class.getMethod("addBatch");
        Method executeBatch = CallableStatement.class.getMethod("executeBatch");
        Method clearBatch = CallableStatement.class.getMethod("clearBatch");

        handler.invoke(null, setString, new Object[]{1, "foo"});
        handler.invoke(null, setInt, new Object[]{2, 10});
        handler.invoke(null, addBatch, null);

        handler.invoke(null, clearBatch, null);


        handler.invoke(null, setString, new Object[]{1, "FOO"});
        handler.invoke(null, setInt, new Object[]{2, 20});
        handler.invoke(null, addBatch, null);

        handler.invoke(null, executeBatch, null);

        verify(stat).setString(1, "foo");
        verify(stat).setInt(2, 10);
        verify(stat).clearBatch();
        verify(stat).setString(1, "FOO");
        verify(stat).setInt(2, 20);
        verify(stat, times(2)).addBatch();

        Map<String, Object> expectedArgs = new LinkedHashMap<>();
        expectedArgs.put("1", "FOO");
        expectedArgs.put("2", 20);

        MockTestUtils.verifyListenerForBatch(listener, DS_NAME, query, expectedArgs);
    }

    @Test
    @SuppressWarnings("unchecked")
    void batchWithClearParameters() throws Throwable {
        final String query = "{call procedure_a}";

        CallableStatement stat = mock(CallableStatement.class);
        ProxyDataSourceListener listener = mock(ProxyDataSourceListener.class);

        StatementProxyHandler handler = getProxyHandler(stat, query, listener, null);

        Method setString = CallableStatement.class.getMethod("setString", int.class, String.class);
        Method setInt = CallableStatement.class.getMethod("setInt", int.class, int.class);
        Method addBatch = CallableStatement.class.getMethod("addBatch");
        Method executeBatch = CallableStatement.class.getMethod("executeBatch");
        Method clearParameters = CallableStatement.class.getMethod("clearParameters");

        handler.invoke(null, setString, new Object[]{1, "foo"});

        handler.invoke(null, clearParameters, null);

        handler.invoke(null, setString, new Object[]{1, "FOO"});
        handler.invoke(null, setInt, new Object[]{2, 10});
        handler.invoke(null, addBatch, null);

        handler.invoke(null, executeBatch, null);

        verify(stat).setString(1, "foo");
        verify(stat).clearParameters();
        verify(stat).setString(1, "FOO");
        verify(stat).setInt(2, 10);
        verify(stat).addBatch();

        Map<String, Object> expectedArgs = new LinkedHashMap<>();
        expectedArgs.put("1", "FOO");
        expectedArgs.put("2", 10);
        MockTestUtils.verifyListenerForBatch(listener, DS_NAME, query, expectedArgs);

    }

    @SuppressWarnings("unchecked")
    @Test
    void clearParameters() throws Throwable {
        final String query = "{call procedure_a}";

        CallableStatement stat = mock(CallableStatement.class);
        ProxyDataSourceListener listener = mock(ProxyDataSourceListener.class);

        StatementProxyHandler handler = getProxyHandler(stat, query, listener, null);
        Method setString = CallableStatement.class.getMethod("setString", int.class, String.class);
        Method setInt = CallableStatement.class.getMethod("setInt", int.class, int.class);
        Method addBatch = CallableStatement.class.getMethod("addBatch");
        Method executeBatch = CallableStatement.class.getMethod("executeBatch");
        Method clearParameters = CallableStatement.class.getMethod("clearParameters");

        handler.invoke(null, setString, new Object[]{1, "foo"});
        handler.invoke(null, setInt, new Object[]{2, 10});
        handler.invoke(null, clearParameters, new Object[]{});
        handler.invoke(null, addBatch, new Object[]{});

        handler.invoke(null, executeBatch, new Object[]{});

        verify(stat).setString(1, "foo");
        verify(stat).setInt(2, 10);
        verify(stat).clearParameters();
        verify(stat).addBatch();

        ArgumentCaptor<QueryExecutionContext> executionInfoCaptor = ArgumentCaptor.forClass(QueryExecutionContext.class);

        verify(listener).afterQuery(executionInfoCaptor.capture());

        List<QueryInfo> queryInfoList = executionInfoCaptor.getValue().getQueries();
        assertThat(queryInfoList).hasSize(1);

        assertThat(queryInfoList.get(0).getParametersList()).hasSize(1);
        List<ParameterSetOperation> firstArgs = queryInfoList.get(0).getParametersList().get(0);
        assertThat(firstArgs).as("Args should be empty").isEmpty();

    }


    private static class Param<T> {
        Class<T> clazz;
        T value;
        int index;
        String strIndex;

        private Param(Class<T> clazz, T value, int index, String strIndex) {
            this.clazz = clazz;
            this.value = value;
            this.index = index;
            this.strIndex = strIndex; // null if not applicable
        }
    }

    private static final Param<Array> PARAM_ARRAY;
    private static final Param<InputStream> PARAM_ASCIISTREAM;
    private static final Param<BigDecimal> PARAM_BIGDECIMAL;
    private static final Param<InputStream> PARAM_BINARYSTREAM;
    private static final Param<Blob> PARAM_BLOB;
    private static final Param<Boolean> PARAM_BOOLEAN;
    private static final Param<Reader> PARAM_CHARACTERSTREAM;
    private static final Param<Clob> PARAM_CLOB;
    private static final Param<Date> PARAM_DATE;
    private static final Param<Double> PARAM_DOUBLE;
    private static final Param<Float> PARAM_FLOAT;
    private static final Param<Integer> PARAM_INT;
    private static final Param<Long> PARAM_LONG;
    private static final Param<Integer> PARAM_NULL;
    private static final Param<Object> PARAM_OBJECT;
    private static final Param<Ref> PARAM_REF;
    private static final Param<Short> PARAM_SHORT;
    private static final Param<String> PARAM_STRING;
    private static final Param<Time> PARAM_TIME;
    private static final Param<Timestamp> PARAM_TIMESTAMP;
    private static final Param<URL> PARAM_URL;

    static {
        PARAM_ARRAY = new Param<>(Array.class, mock(Array.class), 1, null);
        PARAM_ASCIISTREAM = new Param<>(InputStream.class, mock(InputStream.class), 2, "ascii");
        PARAM_BIGDECIMAL = new Param<>(BigDecimal.class, mock(BigDecimal.class), 3, "bigdecimal");
        PARAM_BINARYSTREAM = new Param<>(InputStream.class, mock(InputStream.class), 4, "binarystream");
        PARAM_BLOB = new Param<>(Blob.class, mock(Blob.class), 5, "blob");
        PARAM_BOOLEAN = new Param<>(Boolean.class, true, 6, "boolean");
        PARAM_CHARACTERSTREAM = new Param<>(Reader.class, mock(Reader.class), 7, "reader");
        PARAM_CLOB = new Param<>(Clob.class, mock(Clob.class), 8, "clob");
        PARAM_DATE = new Param<>(Date.class, mock(Date.class), 9, "date");
        PARAM_DOUBLE = new Param<>(double.class, 10.0d, 10, "double");
        PARAM_FLOAT = new Param<>(Float.class, 20f, 11, "float");
        PARAM_INT = new Param<>(int.class, 30, 12, "int");
        PARAM_LONG = new Param<>(long.class, 40L, 13, "long");
        PARAM_NULL = new Param<>(int.class, Types.VARCHAR, 14, "null");
        PARAM_OBJECT = new Param<>(Object.class, mock(Object.class), 15, "object");
        PARAM_REF = new Param<>(Ref.class, mock(Ref.class), 16, null);
        PARAM_SHORT = new Param<>(short.class, (short) 50, 17, "short");
        PARAM_STRING = new Param<>(String.class, "str", 18, "string");
        PARAM_TIME = new Param<>(Time.class, mock(Time.class), 19, "time");
        PARAM_TIMESTAMP = new Param<>(Timestamp.class, mock(Timestamp.class), 20, "timestamp");
        try {
            PARAM_URL = new Param<>(URL.class, new URL("http://foo.com"), 21, "url");
        } catch (Exception e) {
            throw new RuntimeException("failed to initialize URL");
        }

    }

    private static final List<Param> PARAMS = new ArrayList<>() {
        {
            add(PARAM_ARRAY);
            add(PARAM_ASCIISTREAM);
            add(PARAM_BIGDECIMAL);
            add(PARAM_BINARYSTREAM);
            add(PARAM_BLOB);
            add(PARAM_BOOLEAN);
            add(PARAM_CHARACTERSTREAM);
            add(PARAM_CLOB);
            add(PARAM_DATE);
            add(PARAM_DOUBLE);
            add(PARAM_FLOAT);
            add(PARAM_INT);
            add(PARAM_LONG);
            add(PARAM_NULL);
            add(PARAM_OBJECT);
            add(PARAM_REF);
            add(PARAM_SHORT);
            add(PARAM_STRING);
            add(PARAM_TIME);
            add(PARAM_TIMESTAMP);
            add(PARAM_URL);
        }
    };


    private void setParameterByPosition(StatementProxyHandler handler) throws Throwable {

        Method setArray = CallableStatement.class.getMethod("setArray", int.class, Array.class);
        Method setAsciiStream = CallableStatement.class.getMethod("setAsciiStream", int.class, InputStream.class);
        Method setBigDecimal = CallableStatement.class.getMethod("setBigDecimal", int.class, BigDecimal.class);
        Method setBinaryStream = CallableStatement.class.getMethod("setBinaryStream", int.class, InputStream.class);
        Method setBlob = CallableStatement.class.getMethod("setBlob", int.class, Blob.class);
        Method setBoolean = CallableStatement.class.getMethod("setBoolean", int.class, boolean.class);
        Method setCharacterStream = CallableStatement.class.getMethod("setCharacterStream", int.class, Reader.class);
        Method setClob = CallableStatement.class.getMethod("setClob", int.class, Clob.class);
        Method setDate = CallableStatement.class.getMethod("setDate", int.class, Date.class);
        Method setDouble = CallableStatement.class.getMethod("setDouble", int.class, double.class);
        Method setFloat = CallableStatement.class.getMethod("setFloat", int.class, float.class);
        Method setInt = CallableStatement.class.getMethod("setInt", int.class, int.class);
        Method setLong = CallableStatement.class.getMethod("setLong", int.class, long.class);
        Method setNull = CallableStatement.class.getMethod("setNull", int.class, int.class);
        Method setObject = CallableStatement.class.getMethod("setObject", int.class, Object.class);
        Method setRef = CallableStatement.class.getMethod("setRef", int.class, Ref.class);
        Method setShort = CallableStatement.class.getMethod("setShort", int.class, short.class);
        Method setString = CallableStatement.class.getMethod("setString", int.class, String.class);
        Method setTime = CallableStatement.class.getMethod("setTime", int.class, Time.class);
        Method setTimestamp = CallableStatement.class.getMethod("setTimestamp", int.class, Timestamp.class);
        Method setURL = CallableStatement.class.getMethod("setURL", int.class, URL.class);

        handler.invoke(null, setArray, new Object[]{PARAM_ARRAY.index, PARAM_ARRAY.value});
        handler.invoke(null, setAsciiStream, new Object[]{PARAM_ASCIISTREAM.index, PARAM_ASCIISTREAM.value});
        handler.invoke(null, setBigDecimal, new Object[]{PARAM_BIGDECIMAL.index, PARAM_BIGDECIMAL.value});
        handler.invoke(null, setBinaryStream, new Object[]{PARAM_BINARYSTREAM.index, PARAM_BINARYSTREAM.value});
        handler.invoke(null, setBlob, new Object[]{PARAM_BLOB.index, PARAM_BLOB.value});
        handler.invoke(null, setBoolean, new Object[]{PARAM_BOOLEAN.index, PARAM_BOOLEAN.value});
        handler.invoke(null, setCharacterStream, new Object[]{PARAM_CHARACTERSTREAM.index, PARAM_CHARACTERSTREAM.value});
        handler.invoke(null, setClob, new Object[]{PARAM_CLOB.index, PARAM_CLOB.value});
        handler.invoke(null, setDate, new Object[]{PARAM_DATE.index, PARAM_DATE.value});
        handler.invoke(null, setDouble, new Object[]{PARAM_DOUBLE.index, PARAM_DOUBLE.value});
        handler.invoke(null, setFloat, new Object[]{PARAM_FLOAT.index, PARAM_FLOAT.value});
        handler.invoke(null, setInt, new Object[]{PARAM_INT.index, PARAM_INT.value});
        handler.invoke(null, setLong, new Object[]{PARAM_LONG.index, PARAM_LONG.value});
        handler.invoke(null, setNull, new Object[]{PARAM_NULL.index, PARAM_NULL.value});
        handler.invoke(null, setObject, new Object[]{PARAM_OBJECT.index, PARAM_OBJECT.value});
        handler.invoke(null, setRef, new Object[]{PARAM_REF.index, PARAM_REF.value});
        handler.invoke(null, setShort, new Object[]{PARAM_SHORT.index, PARAM_SHORT.value});
        handler.invoke(null, setString, new Object[]{PARAM_STRING.index, PARAM_STRING.value});
        handler.invoke(null, setTime, new Object[]{PARAM_TIME.index, PARAM_TIME.value});
        handler.invoke(null, setTimestamp, new Object[]{PARAM_TIMESTAMP.index, PARAM_TIMESTAMP.value});
        handler.invoke(null, setURL, new Object[]{PARAM_URL.index, PARAM_URL.value});
    }

    private void setParameterByName(StatementProxyHandler handler) throws Throwable {

        Method setAsciiStream = CallableStatement.class.getMethod("setAsciiStream", String.class, InputStream.class);
        Method setBigDecimal = CallableStatement.class.getMethod("setBigDecimal", String.class, BigDecimal.class);
        Method setBinaryStream = CallableStatement.class.getMethod("setBinaryStream", String.class, InputStream.class);
        Method setBlob = CallableStatement.class.getMethod("setBlob", String.class, Blob.class);
        Method setBoolean = CallableStatement.class.getMethod("setBoolean", String.class, boolean.class);
        Method setCharacterStream = CallableStatement.class.getMethod("setCharacterStream", String.class, Reader.class);
        Method setClob = CallableStatement.class.getMethod("setClob", String.class, Clob.class);
        Method setDate = CallableStatement.class.getMethod("setDate", String.class, Date.class);
        Method setDouble = CallableStatement.class.getMethod("setDouble", String.class, double.class);
        Method setFloat = CallableStatement.class.getMethod("setFloat", String.class, float.class);
        Method setInt = CallableStatement.class.getMethod("setInt", String.class, int.class);
        Method setLong = CallableStatement.class.getMethod("setLong", String.class, long.class);
        Method setNull = CallableStatement.class.getMethod("setNull", String.class, int.class);
        Method setObject = CallableStatement.class.getMethod("setObject", String.class, Object.class);
        Method setShort = CallableStatement.class.getMethod("setShort", String.class, short.class);
        Method setString = CallableStatement.class.getMethod("setString", String.class, String.class);
        Method setTime = CallableStatement.class.getMethod("setTime", String.class, Time.class);
        Method setTimestamp = CallableStatement.class.getMethod("setTimestamp", String.class, Timestamp.class);
        Method setURL = CallableStatement.class.getMethod("setURL", String.class, URL.class);


        handler.invoke(null, setAsciiStream, new Object[]{PARAM_ASCIISTREAM.strIndex, PARAM_ASCIISTREAM.value});
        handler.invoke(null, setBigDecimal, new Object[]{PARAM_BIGDECIMAL.strIndex, PARAM_BIGDECIMAL.value});
        handler.invoke(null, setBinaryStream, new Object[]{PARAM_BINARYSTREAM.strIndex, PARAM_BINARYSTREAM.value});
        handler.invoke(null, setBlob, new Object[]{PARAM_BLOB.strIndex, PARAM_BLOB.value});
        handler.invoke(null, setBoolean, new Object[]{PARAM_BOOLEAN.strIndex, PARAM_BOOLEAN.value});
        handler.invoke(null, setCharacterStream, new Object[]{PARAM_CHARACTERSTREAM.strIndex, PARAM_CHARACTERSTREAM.value});
        handler.invoke(null, setClob, new Object[]{PARAM_CLOB.strIndex, PARAM_CLOB.value});
        handler.invoke(null, setDate, new Object[]{PARAM_DATE.strIndex, PARAM_DATE.value});
        handler.invoke(null, setDouble, new Object[]{PARAM_DOUBLE.strIndex, PARAM_DOUBLE.value});
        handler.invoke(null, setFloat, new Object[]{PARAM_FLOAT.strIndex, PARAM_FLOAT.value});
        handler.invoke(null, setInt, new Object[]{PARAM_INT.strIndex, PARAM_INT.value});
        handler.invoke(null, setLong, new Object[]{PARAM_LONG.strIndex, PARAM_LONG.value});
        handler.invoke(null, setNull, new Object[]{PARAM_NULL.strIndex, PARAM_NULL.value});
        handler.invoke(null, setObject, new Object[]{PARAM_OBJECT.strIndex, PARAM_OBJECT.value});
        handler.invoke(null, setShort, new Object[]{PARAM_SHORT.strIndex, PARAM_SHORT.value});
        handler.invoke(null, setString, new Object[]{PARAM_STRING.strIndex, PARAM_STRING.value});
        handler.invoke(null, setTime, new Object[]{PARAM_TIME.strIndex, PARAM_TIME.value});
        handler.invoke(null, setTimestamp, new Object[]{PARAM_TIMESTAMP.strIndex, PARAM_TIMESTAMP.value});
        handler.invoke(null, setURL, new Object[]{PARAM_URL.strIndex, PARAM_URL.value});
    }

    private void verifyParametersByPosition(CallableStatement mockStatement) throws Exception {
        verify(mockStatement).setArray(PARAM_ARRAY.index, PARAM_ARRAY.value);
        verify(mockStatement).setAsciiStream(PARAM_ASCIISTREAM.index, PARAM_ASCIISTREAM.value);
        verify(mockStatement).setBigDecimal(PARAM_BIGDECIMAL.index, PARAM_BIGDECIMAL.value);
        verify(mockStatement).setBinaryStream(PARAM_BINARYSTREAM.index, PARAM_BINARYSTREAM.value);
        verify(mockStatement).setBlob(PARAM_BLOB.index, PARAM_BLOB.value);
        verify(mockStatement).setBoolean(PARAM_BOOLEAN.index, PARAM_BOOLEAN.value);
        verify(mockStatement).setCharacterStream(PARAM_CHARACTERSTREAM.index, PARAM_CHARACTERSTREAM.value);
        verify(mockStatement).setClob(PARAM_CLOB.index, PARAM_CLOB.value);
        verify(mockStatement).setDate(PARAM_DATE.index, PARAM_DATE.value);
        verify(mockStatement).setDouble(PARAM_DOUBLE.index, PARAM_DOUBLE.value);
        verify(mockStatement).setFloat(PARAM_FLOAT.index, PARAM_FLOAT.value);
        verify(mockStatement).setInt(PARAM_INT.index, PARAM_INT.value);
        verify(mockStatement).setLong(PARAM_LONG.index, PARAM_LONG.value);
        verify(mockStatement).setNull(PARAM_NULL.index, PARAM_NULL.value);
        verify(mockStatement).setObject(PARAM_OBJECT.index, PARAM_OBJECT.value);
        verify(mockStatement).setRef(PARAM_REF.index, PARAM_REF.value);
        verify(mockStatement).setShort(PARAM_SHORT.index, PARAM_SHORT.value);
        verify(mockStatement).setString(PARAM_STRING.index, PARAM_STRING.value);
        verify(mockStatement).setTime(PARAM_TIME.index, PARAM_TIME.value);
        verify(mockStatement).setTimestamp(PARAM_TIMESTAMP.index, PARAM_TIMESTAMP.value);
        verify(mockStatement).setURL(PARAM_URL.index, PARAM_URL.value);
    }

    private void verifyParametersByName(CallableStatement mockStatement) throws Exception {
        verify(mockStatement).setAsciiStream(PARAM_ASCIISTREAM.strIndex, PARAM_ASCIISTREAM.value);
        verify(mockStatement).setBigDecimal(PARAM_BIGDECIMAL.strIndex, PARAM_BIGDECIMAL.value);
        verify(mockStatement).setBinaryStream(PARAM_BINARYSTREAM.strIndex, PARAM_BINARYSTREAM.value);
        verify(mockStatement).setBlob(PARAM_BLOB.strIndex, PARAM_BLOB.value);
        verify(mockStatement).setBoolean(PARAM_BOOLEAN.strIndex, PARAM_BOOLEAN.value);
        verify(mockStatement).setCharacterStream(PARAM_CHARACTERSTREAM.strIndex, PARAM_CHARACTERSTREAM.value);
        verify(mockStatement).setClob(PARAM_CLOB.strIndex, PARAM_CLOB.value);
        verify(mockStatement).setDate(PARAM_DATE.strIndex, PARAM_DATE.value);
        verify(mockStatement).setDouble(PARAM_DOUBLE.strIndex, PARAM_DOUBLE.value);
        verify(mockStatement).setFloat(PARAM_FLOAT.strIndex, PARAM_FLOAT.value);
        verify(mockStatement).setInt(PARAM_INT.strIndex, PARAM_INT.value);
        verify(mockStatement).setLong(PARAM_LONG.strIndex, PARAM_LONG.value);
        verify(mockStatement).setNull(PARAM_NULL.strIndex, PARAM_NULL.value);
        verify(mockStatement).setObject(PARAM_OBJECT.strIndex, PARAM_OBJECT.value);
        verify(mockStatement).setShort(PARAM_SHORT.strIndex, PARAM_SHORT.value);
        verify(mockStatement).setString(PARAM_STRING.strIndex, PARAM_STRING.value);
        verify(mockStatement).setTime(PARAM_TIME.strIndex, PARAM_TIME.value);
        verify(mockStatement).setTimestamp(PARAM_TIMESTAMP.strIndex, PARAM_TIMESTAMP.value);
        verify(mockStatement).setURL(PARAM_URL.strIndex, PARAM_URL.value);
    }

    enum ParamStatus {
        NO_PARAM, BY_POSITION, BY_NAME
    }

    private void verifyListenerWithNoParam(ProxyDataSourceListener listener, String methodName, String query) {
        verifyListener(listener, methodName, query, ParamStatus.NO_PARAM);
    }

    private void verifyListenerWithParamByPosition(ProxyDataSourceListener listener, String methodName, String query) {
        verifyListener(listener, methodName, query, ParamStatus.BY_POSITION);
    }

    private void verifyListenerWithParamByName(ProxyDataSourceListener listener, String methodName, String query) {
        verifyListener(listener, methodName, query, ParamStatus.BY_NAME);
    }

    @SuppressWarnings("unchecked")
    private void verifyListener(ProxyDataSourceListener listener, String methodName, String query, ParamStatus paramStatus) {
        ArgumentCaptor<QueryExecutionContext> executionInfoCaptor = ArgumentCaptor.forClass(QueryExecutionContext.class);

        verify(listener).afterQuery(executionInfoCaptor.capture());

        QueryExecutionContext execInfo = executionInfoCaptor.getValue();
        assertThat(execInfo.getMethod()).isNotNull();
        assertThat(execInfo.getMethod().getName()).isEqualTo(methodName);

        assertThat(execInfo.getMethodArgs()).isEmpty();
        assertThat(execInfo.getDataSourceName()).isEqualTo(DS_NAME);
        assertThat(execInfo.getThrowable()).isNull();

        List<QueryInfo> queryInfoList = executionInfoCaptor.getValue().getQueries();
        assertThat(queryInfoList).hasSize(1);
        QueryInfo queryInfo = queryInfoList.get(0);
        assertThat(queryInfo.getQuery()).isEqualTo(query);

        // TODO: clean up the comparison logic

        List<List<ParameterSetOperation>> queryArgsList = queryInfo.getParametersList();
        assertThat(queryArgsList).as("non-batch exec should have only one params.").hasSize(1);

        Map<String, Object> queryArgs = new HashMap<>();
        for (ParameterSetOperation operation : queryArgsList.get(0)) {
            Object[] args = operation.getArgs();
            queryArgs.put(args[0].toString(), args[1]);
        }
        if (ParamStatus.NO_PARAM != paramStatus) {
            if (ParamStatus.BY_POSITION == paramStatus) {
                assertThat(queryArgs).hasSameSizeAs(PARAMS);

                for (int i = 0; i < PARAMS.size(); i++) {
                    Param param = PARAMS.get(i);
                    String index = Integer.toString(param.index);  // param map key is String
                    Object value = queryArgs.get(index);

//                    assertThat(value).isInstanceOf(param.clazz);
                    assertThat(value).isEqualTo(param.value);
                }

            } else {
                // By name

                int totalSetParamCallForByName = 0;
                for (Param param : PARAMS) {
                    String index = param.strIndex;
                    if (index == null) {
                        continue;  // some params are only for by position
                    }
                    totalSetParamCallForByName++;

                    Object value = queryArgs.get(index);

//                    assertThat(value).isEqualTo(param.clazz);
                    assertThat(value).isEqualTo(param.value);
                }

                assertThat(queryArgs).hasSize(totalSetParamCallForByName);
            }
        }
    }

    private StatementProxyHandler getProxyHandler(CallableStatement cs, String query, ProxyDataSourceListener listener, Connection proxyConnection) {
        ConnectionInfo connectionInfo = new ConnectionInfo();
        connectionInfo.setDataSourceName(DS_NAME);

        // tests pass null for "no listener"
        ProxyConfig proxyConfig = ProxyConfig.Builder.create().listener(listener != null ? listener : new ProxyDataSourceListener() { }).build();


        return StatementProxyHandler.Builder.create()
                .statement(cs, StatementType.CALLABLE)
                .query(query)
                .connectionInfo(connectionInfo)
                .proxyConnection(proxyConnection)
                .proxyConfig(proxyConfig)
                .build();
    }


    @Test
    void getTarget() throws Throwable {
        CallableStatement orig = mock(CallableStatement.class);
        StatementProxyHandler handler = getProxyHandler(orig, null, null, null);

        Method method = ProxyJdbcObject.class.getMethod("getTarget");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isSameAs(orig);
    }

    @Test
    void unwrap() throws Throwable {
        CallableStatement mock = mock(CallableStatement.class);
        when(mock.unwrap(String.class)).thenReturn("called");

        StatementProxyHandler handler = getProxyHandler(mock, null, null, null);
        Method method = CallableStatement.class.getMethod("unwrap", Class.class);
        Object result = handler.invoke(null, method, new Object[]{String.class});

        verify(mock).unwrap(String.class);
        assertThat(result).isEqualTo("called");
    }

    @Test
    void isWrapperFor() throws Throwable {
        CallableStatement mock = mock(CallableStatement.class);
        when(mock.isWrapperFor(String.class)).thenReturn(true);

        StatementProxyHandler handler = getProxyHandler(mock, null, null, null);

        Method method = CallableStatement.class.getMethod("isWrapperFor", Class.class);
        Object result = handler.invoke(null, method, new Object[]{String.class});

        verify(mock).isWrapperFor(String.class);
        assertThat(result).isEqualTo(true);
    }

    @Test
    void getConnection() throws Throwable {
        Connection conn = mock(Connection.class);
        CallableStatement stat = mock(CallableStatement.class);

        when(stat.getConnection()).thenReturn(conn);
        StatementProxyHandler handler = getProxyHandler(stat, null, null, conn);

        Method method = CallableStatement.class.getMethod("getConnection");
        Object result = handler.invoke(null, method, null);

        assertThat(result).isSameAs(conn);
    }

    @Test
    void methodExecutionListener() throws Throwable {
        CallCheckMethodListener listener = new CallCheckMethodListener();
        ProxyConfig proxyConfig = ProxyConfig.Builder.create().listener(listener).build();

        CallableStatement cs = mock(CallableStatement.class);

        ConnectionInfo connectionInfo = new ConnectionInfo();
        connectionInfo.setDataSourceName(DS_NAME);

        StatementProxyHandler handler = new StatementProxyHandler.Builder()
                .statement(cs, StatementType.CALLABLE)
                .connectionInfo(connectionInfo)
                .proxyConfig(proxyConfig)
                .build();

        Method method = CallableStatement.class.getMethod("wasNull");
        handler.invoke(null, method, new Object[]{});

        assertThat(listener.isBeforeMethodCalled()).isTrue();
        assertThat(listener.isAfterMethodCalled()).isTrue();

        MethodExecutionContext executionContext = listener.getAfterMethodContext();
        assertThat(executionContext.getMethod().getDeclaringClass()).as("method should come from interface").isSameAs(CallableStatement.class);
        assertThat(executionContext.getMethod().getName()).isSameAs("wasNull");
        assertThat(executionContext.getTarget()).isSameAs(cs);
        assertThat(executionContext.getConnectionInfo()).isSameAs(connectionInfo);

    }

    @Test
    void proxyConfig() throws Throwable {
        CallableStatement cs = mock(CallableStatement.class);
        ProxyConfig proxyConfig = ProxyConfig.Builder.create().build();
        StatementProxyHandler handler = StatementProxyHandler.Builder.create()
                .statement(cs, StatementType.CALLABLE)
                .proxyConfig(proxyConfig)
                .build();
        Method method = ProxyJdbcObject.class.getMethod("getProxyConfig");
        Object result = handler.invoke(null, method, null);
        assertThat(result).isSameAs(proxyConfig);
    }

}
