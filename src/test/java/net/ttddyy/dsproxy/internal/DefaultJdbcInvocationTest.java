package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.JdbcInterceptor;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DefaultJdbcInvocationTest {

    private final List<String> log = new ArrayList<>();
    private final Connection conn = mock(Connection.class);

    private JdbcInterceptor logging(String name) {
        return invocation -> {
            this.log.add(name + ">");
            try {
                return invocation.proceed();
            } finally {
                this.log.add("<" + name);
            }
        };
    }

    private DefaultJdbcInvocation invocation(List<JdbcInterceptor> interceptors, Method method, Object... args) {
        MethodExecutionContext ctx = MethodExecutionContext.Builder.create().target(this.conn).method(method).methodArgs(args).build();
        return new DefaultJdbcInvocation(interceptors, this.conn, method, args, ctx, null);
    }

    private static Method getAutoCommit() throws Exception {
        return Connection.class.getMethod("getAutoCommit");
    }

    @Test
    void nestsInRegistrationOrder() throws Throwable {
        when(this.conn.getAutoCommit()).thenAnswer(i -> {
            this.log.add("driver");
            return true;
        });
        Object result = invocation(List.of(logging("A"), logging("B"), logging("C")), getAutoCommit()).proceed();
        assertThat(result).isEqualTo(true);
        assertThat(this.log).containsExactly("A>", "B>", "C>", "driver", "<C", "<B", "<A");
    }

    @Test
    void shortCircuitSkipsInnerAndDriver() throws Throwable {
        List<Object> seenByA = new ArrayList<>();
        JdbcInterceptor a = invocation -> {
            Object r = invocation.proceed();
            seenByA.add(r);
            return r;
        };
        JdbcInterceptor b = invocation -> Boolean.TRUE;
        Object result = invocation(List.of(a, b, logging("C")), getAutoCommit()).proceed();
        assertThat(result).isEqualTo(Boolean.TRUE);
        assertThat(seenByA).containsExactly(Boolean.TRUE);
        assertThat(this.log).isEmpty();
        verify(this.conn, never()).getAutoCommit();
    }

    @Test
    void proceedTwiceCallsInnerTwice() throws Throwable {
        when(this.conn.getAutoCommit()).thenAnswer(i -> {
            this.log.add("driver");
            return true;
        });
        JdbcInterceptor b = invocation -> {
            invocation.proceed();
            return invocation.proceed();
        };
        invocation(List.of(logging("A"), b, logging("C")), getAutoCommit()).proceed();
        assertThat(this.log).containsExactly("A>", "C>", "driver", "<C", "C>", "driver", "<C", "<A");
    }

    @Test
    void driverExceptionIsUnwrapped() throws Exception {
        SQLException boom = new SQLException("boom");
        when(this.conn.getAutoCommit()).thenThrow(boom);
        List<Throwable> seenByC = new ArrayList<>();
        JdbcInterceptor c = invocation -> {
            try {
                return invocation.proceed();
            } catch (Throwable t) {
                seenByC.add(t);
                throw t;
            }
        };
        assertThatThrownBy(() -> invocation(List.of(logging("A"), c), getAutoCommit()).proceed()).isSameAs(boom);
        assertThat(seenByC).singleElement().isSameAs(boom).isNotInstanceOf(InvocationTargetException.class);
    }

    @Test
    void getArgsReturnsCopy() throws Throwable {
        when(this.conn.nativeSQL("select 1")).thenReturn("ok");
        JdbcInterceptor mutating = invocation -> {
            invocation.getArgs()[0] = "x";
            return invocation.proceed();
        };
        Method nativeSql = Connection.class.getMethod("nativeSQL", String.class);
        Object result = invocation(List.of(mutating), nativeSql, "select 1").proceed();
        assertThat(result).isEqualTo("ok");
        verify(this.conn).nativeSQL("select 1");
    }

    @Test
    void noInterceptorsCallsDriver() throws Throwable {
        when(this.conn.getAutoCommit()).thenReturn(true);
        assertThat(invocation(List.of(), getAutoCommit()).proceed()).isEqualTo(true);
    }

    @Test
    void exposesCallDetails() throws Throwable {
        Method m = getAutoCommit();
        DefaultJdbcInvocation inv = invocation(List.of(), m);
        assertThat(inv.getTarget()).isSameAs(this.conn);
        assertThat(inv.getMethod()).isEqualTo(m);
        assertThat(inv.getMethodContext().getTarget()).isSameAs(this.conn);
        assertThat(inv.getQueryContext()).isNull();
    }
}
