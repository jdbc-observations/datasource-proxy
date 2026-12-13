package net.ttddyy.dsproxy;

import java.io.Closeable;
import java.util.concurrent.atomic.AtomicBoolean;
import net.ttddyy.dsproxy.listener.CallCheckMethodListener;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.CompositeProxyDataSourceListener;
import net.ttddyy.dsproxy.proxy.ProxyJdbcObject;
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;
import org.assertj.core.api.ThrowableAssert;
import org.hsqldb.jdbc.JDBCDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import javax.sql.XADataSource;
import java.io.IOException;
import java.io.PrintWriter;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;


/**
 * TODO: clean up & rewrite
 *
 * @author Tadaya Tsuyukubo
 * @author Réda Housni Alaoui
 */
public class DataSourceProxyTest {

    private DataSource originalDataSource;
    private DataSource proxyDataSource;
    private TestListener listener;
    private CallCheckMethodListener methodListener;

    @BeforeEach
    void setup() throws Exception {
        this.originalDataSource = TestUtils.getDataSourceWithData();

        this.listener = new TestListener();
        this.methodListener = new CallCheckMethodListener();

        this.proxyDataSource = ProxyDataSourceBuilder.create(this.originalDataSource)
                .listener(this.listener)
                .listener(this.methodListener)
                .build();
    }

    @AfterEach
    void teardown() throws Exception {
        TestUtils.shutdown(this.proxyDataSource);
    }

    public void example() throws Exception {
        Connection conn = proxyDataSource.getConnection();
        Statement st = conn.createStatement();
        st.executeUpdate("create table aa ( a varchar(5) primary key );");
        st.executeUpdate("insert into aa ( a )values ('abc');");
        ResultSet rs = st.executeQuery("select a from aa;");
        rs.next();
        String val = rs.getString("a");
        System.out.println(val);
    }

    @Test
    void lateListenerIsVisibleToOpenConnection() throws Exception {
        Connection conn = this.proxyDataSource.getConnection();  // opened before the listener is added
        TestListener added = new TestListener();
        ((CompositeProxyDataSourceListener) ((ProxyJdbcObject) this.proxyDataSource).getProxyConfig().getListener()).add(added);

        Statement st = conn.createStatement();
        st.executeQuery("select * from emp;");

        assertThat(added.getBeforeCount()).isEqualTo(1);
        assertThat(added.getAfterCount()).isEqualTo(1);
        conn.close();
    }

    @Test
    void statementWithExecuteUpdateQuery() throws Exception {
        Connection conn = proxyDataSource.getConnection();
        Statement st = conn.createStatement();
        st.executeUpdate("create table aa ( a varchar(5) primary key );");

        assertThat(listener.getBeforeCount()).isOne();
        assertThat(listener.getAfterCount()).isOne();
    }

    @Test
    void statementWithExecuteQuery() throws Exception {
        Connection conn = proxyDataSource.getConnection();
        Statement st = conn.createStatement();
        st.executeQuery("SELECT * FROM INFORMATION_SCHEMA.TABLES;");  // hsqldb system table

        assertThat(listener.getBeforeCount()).isOne();
        assertThat(listener.getAfterCount()).isOne();
    }

    @Test
    void useStatement() throws Exception {
        Connection conn = proxyDataSource.getConnection();
        Statement st = conn.createStatement();
        st.executeQuery("select * from emp;");

        assertThat(listener.getBeforeCount()).isOne();
        assertThat(listener.getAfterCount()).isOne();
    }

    @Test
    void usePreparedStatement() throws Exception {
        Connection conn = proxyDataSource.getConnection();
        PreparedStatement st = conn.prepareStatement("select * from emp");
        st.executeQuery();

        assertThat(listener.getBeforeCount()).isOne();
        assertThat(listener.getAfterCount()).isOne();
    }

    @Test
    void usePreapareCall() throws Exception {
        Connection conn = proxyDataSource.getConnection();
        CallableStatement st = conn.prepareCall("select * from emp");
        st.execute();
    }

    @Test
    void statementGetConnection() throws Exception {
        Connection proxyConn = proxyDataSource.getConnection();
        Statement st = proxyConn.createStatement();
        Connection conn = st.getConnection();

        assertThat(conn).isSameAs(proxyConn);
    }

    @Test
    void preparedGetConnection() throws Exception {
        Connection proxyConn = proxyDataSource.getConnection();
        PreparedStatement ps = proxyConn.prepareStatement("select * from emp");
        Connection conn = ps.getConnection();

        assertThat(conn).isSameAs(proxyConn);
    }

    @Test
    void callableGetConnection() throws Exception {
        Connection proxyConn = proxyDataSource.getConnection();
        CallableStatement cs = proxyConn.prepareCall("select * from emp");
        Connection conn = cs.getConnection();

        assertThat(conn).isSameAs(proxyConn);
    }

    @Test
    void methodExecutionListener() throws Throwable {
        assertThat(this.methodListener.isBeforeMethodCalled()).isFalse();
        assertThat(this.methodListener.isAfterMethodCalled()).isFalse();

        Connection connection = proxyDataSource.getConnection();

        assertThat(this.methodListener.isBeforeMethodCalled()).withFailMessage("methodListener should be called for getConnection").isTrue();
        assertThat(this.methodListener.isAfterMethodCalled()).withFailMessage("methodListener should be called for getConnection").isTrue();

        MethodExecutionContext context = this.methodListener.getAfterMethodContext();
        assertThat(context.getTarget()).isSameAs(this.originalDataSource);
        assertThat(context.getResult()).isSameAs(connection);
        assertThat(context.getMethod().getDeclaringClass()).isSameAs(DataSource.class);
        assertThat(context.getMethod().getName()).isEqualTo("getConnection");
        assertThat(context.getConnectionInfo()).isNotNull();

        this.methodListener.reset();

        proxyDataSource.getConnection("sa", "");

        assertThat(this.methodListener.isBeforeMethodCalled()).withFailMessage("methodListener should be called for getConnection").isTrue();
        assertThat(this.methodListener.isAfterMethodCalled()).withFailMessage("methodListener should be called for getConnection").isTrue();

        this.methodListener.reset();

        ((Closeable) proxyDataSource).close();
        assertThat(this.methodListener.isBeforeMethodCalled()).withFailMessage("methodListener should NOT be called for close").isFalse();
        assertThat(this.methodListener.isAfterMethodCalled()).withFailMessage("methodListener should NOT be called for close").isFalse();

        this.methodListener.reset();

        proxyDataSource.getLoginTimeout();
        assertThat(this.methodListener.isBeforeMethodCalled()).withFailMessage("methodListener should be called for getLoginTimeout").isTrue();
        assertThat(this.methodListener.isAfterMethodCalled()).withFailMessage("methodListener should be called for getLoginTimeout").isTrue();

        this.methodListener.reset();

        proxyDataSource.setLoginTimeout(100);
        assertThat(this.methodListener.isBeforeMethodCalled()).withFailMessage("methodListener should be called for setLoginTimeout").isTrue();
        assertThat(this.methodListener.isAfterMethodCalled()).withFailMessage("methodListener should be called for setLoginTimeout").isTrue();

        this.methodListener.reset();

        PrintWriter writer = proxyDataSource.getLogWriter();
        assertThat(this.methodListener.isBeforeMethodCalled()).withFailMessage("methodListener should be called for getLogWriter").isTrue();
        assertThat(this.methodListener.isAfterMethodCalled()).withFailMessage("methodListener should be called for getLogWriter").isTrue();

        this.methodListener.reset();

        proxyDataSource.setLogWriter(writer);
        assertThat(this.methodListener.isBeforeMethodCalled()).withFailMessage("methodListener should be called for setLogWriter").isTrue();
        assertThat(this.methodListener.isAfterMethodCalled()).withFailMessage("methodListener should be called for setLogWriter").isTrue();
    }

    @Test
    void connectionClose() throws Exception {
        ConnectionIdManager connIdManager = ((ProxyJdbcObject) proxyDataSource).getProxyConfig().getConnectionIdManager();
        Connection conn = proxyDataSource.getConnection();
        Statement st = conn.createStatement();

        ConnectionInfo connInfo = this.methodListener.getBeforeMethodContext().getConnectionInfo();
        assertThat(connInfo.isClosed()).isFalse();
        assertThat(connIdManager.getOpenConnectionIds()).containsOnly(connInfo.getConnectionId());

        st.close();
        assertThat(connInfo.isClosed()).isFalse();
        assertThat(connIdManager.getOpenConnectionIds()).containsOnly(connInfo.getConnectionId());

        conn.close();
        assertThat(connInfo.isClosed()).isTrue();
        assertThat(connIdManager.getOpenConnectionIds()).isEmpty();
    }

    @Test
    void commitAndRollbackCount() throws Exception {
        Connection conn = proxyDataSource.getConnection();
        Statement st = conn.createStatement();

        ConnectionInfo connInfo = this.methodListener.getBeforeMethodContext().getConnectionInfo();

        st.close();
        conn.commit();
        assertThat(connInfo.getCommitCount()).isOne();
        assertThat(connInfo.getRollbackCount()).isZero();

        conn.commit();
        assertThat(connInfo.getCommitCount()).isEqualTo(2);
        assertThat(connInfo.getRollbackCount()).isZero();

        conn.rollback();
        assertThat(connInfo.getCommitCount()).isEqualTo(2);
        assertThat(connInfo.getRollbackCount()).isOne();

        conn.rollback();
        assertThat(connInfo.getCommitCount()).isEqualTo(2);
        assertThat(connInfo.getRollbackCount()).isEqualTo(2);
    }

    @Test
    void autoCloseable() throws Exception {
        // DS that implements AutoCloseable but not Closeable
        DataSource ds = mock(DataSource.class, withSettings().extraInterfaces(AutoCloseable.class));
        ((Closeable) ProxyDataSourceBuilder.create(ds).build()).close();

        verify((AutoCloseable) ds).close();
    }

    @Test
    void closeProxyOfAutoCloseableViaClose() throws Exception {
		DataSource ds = mock(DataSource.class);
		when(ds.isWrapperFor(AutoCloseable.class)).thenReturn(true);

		AtomicBoolean closed = new AtomicBoolean();
		AutoCloseable autoCloseable = () -> closed.set(true);
		when(ds.unwrap(AutoCloseable.class)).thenReturn(autoCloseable);

		((Closeable) ProxyDataSourceBuilder.create(ds).build()).close();
		assertThat(closed).isTrue();
	}

    @Test
    void closeProxyOfCloseableViaClose() throws Exception {
		DataSource ds = mock(DataSource.class);
		when(ds.isWrapperFor(Closeable.class)).thenReturn(true);

		AtomicBoolean closed = new AtomicBoolean();
		Closeable closeable = () -> closed.set(true);
		when(ds.unwrap(Closeable.class)).thenReturn(closeable);

		((Closeable) ProxyDataSourceBuilder.create(ds).build()).close();
		assertThat(closed).isTrue();
	}

    @Test
    void closeProxyOfAutoCloseableViaUnwrap() throws Exception {
		DataSource ds = mock(DataSource.class);
		when(ds.isWrapperFor(AutoCloseable.class)).thenReturn(true);

		AtomicBoolean closed = new AtomicBoolean();
		AutoCloseable autoCloseable = () -> closed.set(true);
		when(ds.unwrap(AutoCloseable.class)).thenReturn(autoCloseable);

		ProxyDataSourceBuilder.create(ds).build().unwrap(AutoCloseable.class).close();
		assertThat(closed).isTrue();
	}

    @Test
    void closeProxyOfCloseableViaUnwrap() throws Exception {
		DataSource ds = mock(DataSource.class);
		when(ds.isWrapperFor(Closeable.class)).thenReturn(true);

		AtomicBoolean closed = new AtomicBoolean();
		Closeable closeable = () -> closed.set(true);
		when(ds.unwrap(Closeable.class)).thenReturn(closeable);

		ProxyDataSourceBuilder.create(ds).build().unwrap(Closeable.class).close();
		assertThat(closed).isTrue();
	}

    @Test
    void getTarget() {
        DataSource original = mock(DataSource.class);
        DataSource proxy = ProxyDataSourceBuilder.create(original).build();
        assertThat(((ProxyJdbcObject) proxy).getTarget()).isSameAs(original);
    }

    @Test
    void buildReturnsClosableProxy() {
        assertThat(this.proxyDataSource).isInstanceOf(ProxyJdbcObject.class).isInstanceOf(Closeable.class);
        assertThat(((ProxyJdbcObject) this.proxyDataSource).getTarget()).isSameAs(this.originalDataSource);
    }

    @Test
    void closeIsNoOpForPlainDataSource() {
        DataSource ds = mock(DataSource.class);  // isWrapperFor returns false
        DataSource proxy = ProxyDataSourceBuilder.create(ds).build();
        assertThatCode(() -> ((Closeable) proxy).close()).doesNotThrowAnyException();
    }

    @Test
    void closeWrapsTargetExceptionAndSkipsListeners() throws Exception {
        DataSource ds = mock(DataSource.class, withSettings().extraInterfaces(AutoCloseable.class));
        doThrow(new Exception("boom")).when((AutoCloseable) ds).close();
        CallCheckMethodListener listener = new CallCheckMethodListener();
        DataSource proxy = ProxyDataSourceBuilder.create(ds).listener(listener).build();

        assertThatThrownBy(() -> ((Closeable) proxy).close())
                .isInstanceOf(IOException.class).hasRootCauseMessage("boom");
        assertThat(listener.isBeforeMethodCalled()).isFalse();
        assertThat(listener.isAfterMethodCalled()).isFalse();
    }

    @Test
    void buildWithoutDataSourceFails() {
        assertThatThrownBy(() -> ProxyDataSourceBuilder.create().build())
                .isInstanceOf(IllegalStateException.class).hasMessage("dataSource is required");
    }

    @Test
    void nonConnectionMethodsReachListeners() throws Exception {
        this.proxyDataSource.getLoginTimeout();
        assertThat(this.methodListener.isBeforeMethodCalled()).isTrue();
        assertThat(this.methodListener.getAfterMethodContext().getMethod().getName()).isEqualTo("getLoginTimeout");
    }

    @Test
    void isWrapperFor() throws Exception {
        assertThat(this.proxyDataSource.isWrapperFor(JDBCDataSource.class)).isTrue();
        assertThat(this.proxyDataSource.isWrapperFor(DataSource.class)).isTrue();

        assertThat(this.proxyDataSource.isWrapperFor(XADataSource.class)).isFalse();
    }

    @Test
    void unwrap() throws Exception {
        assertThat(this.proxyDataSource.unwrap(JDBCDataSource.class)).isSameAs(this.originalDataSource);
        assertThat(this.proxyDataSource.unwrap(DataSource.class)).isSameAs(this.originalDataSource);  // delegates to the target

        assertThatThrownBy(new ThrowableAssert.ThrowingCallable() {
            @Override
            public void call() throws Throwable {
                DataSourceProxyTest.this.proxyDataSource.unwrap(XADataSource.class);
            }
        }).isInstanceOf(SQLException.class);
    }
}
