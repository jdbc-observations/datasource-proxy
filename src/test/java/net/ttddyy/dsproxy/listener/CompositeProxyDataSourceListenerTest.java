package net.ttddyy.dsproxy.listener;

import net.ttddyy.dsproxy.internal.MutableQueryExecutionContext;

import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import net.ttddyy.dsproxy.listener.ResultRowContext;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * Test for {@link CompositeProxyDataSourceListener}.
 */
class CompositeProxyDataSourceListenerTest {

    @Test
    void beforeInRegistrationOrderAfterInReverse() {
        List<String> calls = new ArrayList<>();
        var composite = new CompositeProxyDataSourceListener(
                List.of(recording("a", calls), recording("b", calls), recording("c", calls)));
        var ctx = new MutableQueryExecutionContext();
        composite.beforeQuery(ctx);
        composite.afterQuery(ctx);
        composite.beforeMethod(methodCtx());
        composite.afterMethod(methodCtx());
        assertThat(calls).containsExactly(
                "a.beforeQuery", "b.beforeQuery", "c.beforeQuery",
                "c.afterQuery", "b.afterQuery", "a.afterQuery",
                "a.beforeMethod", "b.beforeMethod", "c.beforeMethod",
                "c.afterMethod", "b.afterMethod", "a.afterMethod");
    }

    @Test
    void beforeQueryThrowsRunsAfterOnEarlierListenersOnly() {
        List<String> calls = new ArrayList<>();
        RuntimeException ex = new RuntimeException("before");
        var composite = new CompositeProxyDataSourceListener(List.of(recording("a", calls),
                throwingOn("beforeQuery", ex, "failing", calls), recording("c", calls)));
        var ctx = new MutableQueryExecutionContext();
        ctx.setSuccess(true);
        assertThatThrownBy(() -> composite.beforeQuery(ctx)).isSameAs(ex);
        assertThat(calls).containsExactly("a.beforeQuery", "failing.beforeQuery", "a.afterQuery");
        assertThat(ctx.getThrowable()).isSameAs(ex);
        assertThat(ctx.isSuccess()).isFalse();
    }

    @Test
    void beforeMethodThrowsRunsAfterOnEarlierListenersOnly() {
        List<String> calls = new ArrayList<>();
        RuntimeException ex = new RuntimeException("before");
        var composite = new CompositeProxyDataSourceListener(List.of(recording("a", calls),
                throwingOn("beforeMethod", ex, "failing", calls), recording("c", calls)));
        var ctx = methodCtx();
        assertThatThrownBy(() -> composite.beforeMethod(ctx)).isSameAs(ex);
        assertThat(calls).containsExactly("a.beforeMethod", "failing.beforeMethod", "a.afterMethod");
        assertThat(ctx.getThrowable()).isSameAs(ex);
    }

    @Test
    void afterThrowsStillRunsRemainingAndSuppresses() {
        List<String> calls = new ArrayList<>();
        RuntimeException e1 = new RuntimeException("e1");
        RuntimeException e2 = new RuntimeException("e2");
        var composite = new CompositeProxyDataSourceListener(List.of(recording("a", calls),
                throwingOn("afterQuery", e1, "f1", calls), throwingOn("afterQuery", e2, "f2", calls)));
        assertThatThrownBy(() -> composite.afterQuery(new MutableQueryExecutionContext())).isSameAs(e2);
        assertThat(e2.getSuppressed()).containsExactly(e1);
        assertThat(calls).containsExactly("f2.afterQuery", "f1.afterQuery", "a.afterQuery");
    }

    @Test
    void afterMethodThrowsStillRunsRemaining() {
        List<String> calls = new ArrayList<>();
        RuntimeException e1 = new RuntimeException("e1");
        var composite = new CompositeProxyDataSourceListener(List.of(recording("a", calls),
                throwingOn("afterMethod", e1, "f1", calls)));
        assertThatThrownBy(() -> composite.afterMethod(methodCtx())).isSameAs(e1);
        assertThat(calls).containsExactly("f1.afterMethod", "a.afterMethod");
    }

    @Test
    void afterThrowsDuringBeforeCleanupIsSuppressedOnBeforeException() {
        List<String> calls = new ArrayList<>();
        RuntimeException e1 = new RuntimeException("after");
        RuntimeException ex = new RuntimeException("before");
        var composite = new CompositeProxyDataSourceListener(List.of(throwingOn("afterQuery", e1, "a", calls),
                recording("b", calls), throwingOn("beforeQuery", ex, "failing", calls)));
        assertThatThrownBy(() -> composite.beforeQuery(new MutableQueryExecutionContext())).isSameAs(ex);
        assertThat(ex.getSuppressed()).containsExactly(e1);
        assertThat(calls).containsExactly("a.beforeQuery", "b.beforeQuery", "failing.beforeQuery",
                "b.afterQuery", "a.afterQuery");
    }

    @Test
    void listenerRethrowingContextThrowableDuringCleanupDoesNotStopCleanup() {
        List<String> calls = new ArrayList<>();
        RuntimeException ex = new RuntimeException("before");
        ProxyDataSourceListener rethrower = new ProxyDataSourceListener() {
            @Override
            public void afterQuery(QueryExecutionContext c) {
                calls.add("rethrower.afterQuery");
                throw (RuntimeException) c.getThrowable();
            }
        };
        var composite = new CompositeProxyDataSourceListener(List.of(recording("first", calls), rethrower,
                throwingOn("beforeQuery", ex, "failing", calls)));
        assertThatThrownBy(() -> composite.beforeQuery(new MutableQueryExecutionContext())).isSameAs(ex);
        assertThat(calls).containsExactly("first.beforeQuery", "failing.beforeQuery", "rethrower.afterQuery",
                "first.afterQuery");
    }

    @Test
    void sameExceptionFromTwoAfterListenersIsNotSelfSuppressed() {
        List<String> calls = new ArrayList<>();
        RuntimeException shared = new RuntimeException("shared");
        var composite = new CompositeProxyDataSourceListener(List.of(recording("a", calls),
                throwingOn("afterQuery", shared, "f1", calls), throwingOn("afterQuery", shared, "f2", calls)));
        assertThatThrownBy(() -> composite.afterQuery(new MutableQueryExecutionContext())).isSameAs(shared);
        assertThat(calls).containsExactly("f2.afterQuery", "f1.afterQuery", "a.afterQuery");
    }

    @Test
    void nonMutableContextStillGetsCleanup() {
        List<String> calls = new ArrayList<>();
        RuntimeException ex = new RuntimeException("before");
        var composite = new CompositeProxyDataSourceListener(List.of(recording("a", calls),
                throwingOn("beforeQuery", ex, "failing", calls)));
        assertThatThrownBy(() -> composite.beforeQuery(mock(QueryExecutionContext.class))).isSameAs(ex);
        assertThat(calls).containsExactly("a.beforeQuery", "failing.beforeQuery", "a.afterQuery");
    }

    @Test
    void errorFromListenerFollowsSameRules() {
        List<String> calls = new ArrayList<>();
        AssertionError error = new AssertionError("boom");
        var composite = new CompositeProxyDataSourceListener(List.of(recording("a", calls),
                throwingOn("beforeQuery", error, "failing", calls)));
        assertThatThrownBy(() -> composite.beforeQuery(new MutableQueryExecutionContext())).isSameAs(error);
        assertThat(calls).containsExactly("a.beforeQuery", "failing.beforeQuery", "a.afterQuery");
    }

    @Test
    void eachResultRowCalledInRegistrationOrder() {
        List<String> calls = new ArrayList<>();
        ProxyDataSourceListener a = new ProxyDataSourceListener() {
            @Override
            public void eachResultRow(ResultRowContext c) {
                calls.add("a");
            }
        };
        ProxyDataSourceListener b = new ProxyDataSourceListener() {
            @Override
            public void eachResultRow(ResultRowContext c) {
                calls.add("b");
            }
        };
        new CompositeProxyDataSourceListener(List.of(a, b)).eachResultRow(null);
        assertThat(calls).containsExactly("a", "b");
    }

    @Test
    void exceptionStopsLaterListenersAndPropagates() {
        List<String> calls = new ArrayList<>();
        ProxyDataSourceListener boom = new ProxyDataSourceListener() {
            @Override
            public void beforeQuery(QueryExecutionContext c) {
                throw new IllegalStateException("boom");
            }
        };
        var composite = new CompositeProxyDataSourceListener(List.of(boom, recording("b", calls)));
        assertThatThrownBy(() -> composite.beforeQuery(new MutableQueryExecutionContext()))
                .isInstanceOf(IllegalStateException.class).hasMessage("boom");
        assertThat(calls).isEmpty();
    }

    @Test
    void listenerImplementingNothingIsNoOp() {
        new CompositeProxyDataSourceListener(List.of(new ProxyDataSourceListener() {
        })).beforeQuery(new MutableQueryExecutionContext());
    }

    @Test
    void addAppendsAndIsVisibleToExistingHolders() {
        var calls = new ArrayList<String>();
        var composite = new CompositeProxyDataSourceListener(new ArrayList<>());
        composite.add(new ProxyDataSourceListener() {
            @Override
            public void beforeQuery(QueryExecutionContext c) {
                calls.add("added");
            }
        });
        composite.beforeQuery(new MutableQueryExecutionContext());
        assertThat(calls).containsExactly("added");
        assertThat(composite.getListeners()).hasSize(1);
    }

    @Test
    void getListenersIsUnmodifiableCopy() {
        var source = new ArrayList<ProxyDataSourceListener>();
        var composite = new CompositeProxyDataSourceListener(source);
        source.add(new ProxyDataSourceListener() {
        });
        assertThat(composite.getListeners()).isEmpty();
        assertThatThrownBy(() -> composite.getListeners().add(new ProxyDataSourceListener() {
        })).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void customValuesRoundTrip() {
        var ctx = new MutableQueryExecutionContext();
        ctx.addCustomValue("k", "v");
        assertThat(ctx.getCustomValue("k", String.class)).isEqualTo("v");
    }

    private static MethodExecutionContext methodCtx() {
        return MethodExecutionContext.Builder.create().build();
    }

    private static ProxyDataSourceListener recording(String name, List<String> calls) {
        return new ProxyDataSourceListener() {
            @Override
            public void beforeQuery(QueryExecutionContext c) {
                calls.add(name + ".beforeQuery");
            }

            @Override
            public void afterQuery(QueryExecutionContext c) {
                calls.add(name + ".afterQuery");
            }

            @Override
            public void beforeMethod(MethodExecutionContext c) {
                calls.add(name + ".beforeMethod");
            }

            @Override
            public void afterMethod(MethodExecutionContext c) {
                calls.add(name + ".afterMethod");
            }
        };
    }

    private static ProxyDataSourceListener throwingOn(String callback, Throwable t, String name, List<String> calls) {
        return new ProxyDataSourceListener() {
            private void call(String cb) {
                calls.add(name + "." + cb);
                if (cb.equals(callback)) {
                    if (t instanceof RuntimeException r) {
                        throw r;
                    }
                    throw (Error) t;
                }
            }

            @Override
            public void beforeQuery(QueryExecutionContext c) {
                call("beforeQuery");
            }

            @Override
            public void afterQuery(QueryExecutionContext c) {
                call("afterQuery");
            }

            @Override
            public void beforeMethod(MethodExecutionContext c) {
                call("beforeMethod");
            }

            @Override
            public void afterMethod(MethodExecutionContext c) {
                call("afterMethod");
            }
        };
    }
}
