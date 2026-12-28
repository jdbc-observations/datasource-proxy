package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.listener.CompositeProxyDataSourceListener;
import net.ttddyy.dsproxy.internal.MutableQueryExecutionContext;
import net.ttddyy.dsproxy.count.DataSourceQueryCounter;
import net.ttddyy.dsproxy.count.QueryCountListener;
import net.ttddyy.dsproxy.count.QueryType;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.count.QueryTypeDetector;
import net.ttddyy.dsproxy.listener.logging.TracingMethodListener;
import net.ttddyy.dsproxy.listener.lifecycle.JdbcLifecycleEventExecutionListener;
import net.ttddyy.dsproxy.listener.lifecycle.JdbcLifecycleEventListener;
import net.ttddyy.dsproxy.listener.logging.LogFixtures;
import net.ttddyy.dsproxy.listener.logging.QueryLogFormatter;
import net.ttddyy.dsproxy.listener.logging.QueryLoggingListener;
import net.ttddyy.dsproxy.listener.logging.RecordingSystemLogger;
import net.ttddyy.dsproxy.listener.logging.SlowQueryLoggingListener;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.lang.System.Logger.Level;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

/**
 * @author Tadaya Tsuyukubo
 */
class ProxyDataSourceBuilderTest {

    // build() needs a target; these tests only inspect the resulting config
    private static final DataSource DS = mock(DataSource.class);

    private static ProxyConfig config(DataSource ds) {
        return ((ProxyJdbcObject) ds).getProxyConfig();
    }



    private final MutableQueryExecutionContext ctx = LogFixtures.prepared();

    @Test
    void logQueryVariants() {
        QueryLoggingListener l = getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logQuery().build(), QueryLoggingListener.class);
        assertThat(l.getFormatter().apply(ctx)).isEqualTo(QueryLogFormatter.defaults().format(ctx));

        List<String> out = new ArrayList<>();
        l = getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logQuery(out::add, () -> true).build(), QueryLoggingListener.class);
        l.afterQuery(ctx);
        assertThat(out).hasSize(1);

        RecordingSystemLogger rec = new RecordingSystemLogger("q", Level.TRACE);
        l = getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logQuery(rec, Level.INFO).build(), QueryLoggingListener.class);
        l.afterQuery(ctx);
        assertThat(rec.messages).singleElement().asString().startsWith("INFO Name:");

        getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logQueryToSysOut().build(), QueryLoggingListener.class);
    }

    @Test
    void logSlowQueryLogsAfterExecution() {
        Duration threshold = Duration.ofSeconds(2);
        List<String> out = new ArrayList<>();
        QueryLoggingListener l = getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logSlowQuery(threshold, out::add, () -> true).build(), QueryLoggingListener.class);

        this.ctx.setElapsedTime(Duration.ofSeconds(1));
        l.afterQuery(this.ctx);
        assertThat(out).isEmpty();

        // equal to the threshold is logged
        this.ctx.setElapsedTime(threshold);
        l.afterQuery(this.ctx);
        assertThat(out).hasSize(1);

        // a failed query that was slow is logged too
        this.ctx.setElapsedTime(Duration.ofSeconds(3));
        this.ctx.setSuccess(false);
        l.afterQuery(this.ctx);
        assertThat(out).hasSize(2);
    }

    @Test
    void logSlowQueryVariants() {
        Duration threshold = Duration.ofSeconds(2);
        RecordingSystemLogger rec = new RecordingSystemLogger("s", Level.TRACE);
        QueryLoggingListener l = getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logSlowQuery(threshold, rec, Level.WARNING).build(), QueryLoggingListener.class);
        this.ctx.setElapsedTime(Duration.ofSeconds(5));
        l.afterQuery(this.ctx);
        assertThat(rec.messages).singleElement().asString().startsWith("WARNING ");

        getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logSlowQuery(threshold).build(), QueryLoggingListener.class);
        getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logSlowQueryToSysOut(threshold).build(), QueryLoggingListener.class);

        assertThatThrownBy(() -> ProxyDataSourceBuilder.create(DS).logSlowQuery(Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void logSlowQueryDuringExecutionVariants() {
        Duration threshold = Duration.ofSeconds(2);
        SlowQueryLoggingListener s = getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logSlowQueryDuringExecution(threshold).build(), SlowQueryLoggingListener.class);
        assertThat(s.getThreshold()).isEqualTo(threshold);

        s = getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logSlowQueryDuringExecution(threshold, new RecordingSystemLogger("s", Level.TRACE), Level.WARNING).build(), SlowQueryLoggingListener.class);
        assertThat(s.getThreshold()).isEqualTo(threshold);

        List<String> out = new ArrayList<>();
        s = getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logSlowQueryDuringExecution(threshold, out::add, () -> true).build(), SlowQueryLoggingListener.class);
        assertThat(s.getThreshold()).isEqualTo(threshold);

        s = getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logSlowQueryDuringExecutionToSysOut(threshold).build(), SlowQueryLoggingListener.class);
        assertThat(s.getThreshold()).isEqualTo(threshold);

        assertThatThrownBy(() -> ProxyDataSourceBuilder.create(DS).logSlowQueryDuringExecution(Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void slowQueryAfterAndDuringCanBeCombined() {
        List<ProxyDataSourceListener> listeners = listeners(config(ProxyDataSourceBuilder.create(DS)
                .logSlowQuery(Duration.ofSeconds(1)).logSlowQueryDuringExecution(Duration.ofSeconds(5)).build()));
        assertThat(listeners).hasSize(2);
        assertThat(listeners.get(0)).isInstanceOf(QueryLoggingListener.class);
        assertThat(listeners.get(1)).isInstanceOf(SlowQueryLoggingListener.class);
    }

    @Test
    void queryLogFormatterAppliesToAll() {
        QueryLogFormatter json = QueryLogFormatter.json();

        DataSource ds = ProxyDataSourceBuilder.create(DS).queryLogFormatter(json).logQuery()
                .logSlowQuery(Duration.ofSeconds(1)).logSlowQueryDuringExecution(Duration.ofSeconds(1)).build();
        assertAllUse(ds, json);

        // order of calls does not matter
        ds = ProxyDataSourceBuilder.create(DS).logQuery().logSlowQuery(Duration.ofSeconds(1))
                .logSlowQueryDuringExecution(Duration.ofSeconds(1)).queryLogFormatter(json).build();
        assertAllUse(ds, json);
    }

    private static void assertAllUse(DataSource ds, QueryLogFormatter expected) {
        List<ProxyDataSourceListener> listeners = listeners(config(ds));
        assertThat(listeners).hasSize(3);
        assertThat(((QueryLoggingListener) listeners.get(0)).getFormatter()).isSameAs(expected);
        assertThat(((QueryLoggingListener) listeners.get(1)).getFormatter()).isSameAs(expected);
        assertThat(((SlowQueryLoggingListener) listeners.get(2)).getFormatter()).isSameAs(expected);
    }

    @Test
    void secondLogCallReplacesFirst() {
        List<String> first = new ArrayList<>();
        QueryLoggingListener l = getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logQuery(first::add, () -> true).logQueryToSysOut().build(), QueryLoggingListener.class);
        l.afterQuery(this.ctx);
        assertThat(first).isEmpty();

        List<String> a = new ArrayList<>();
        List<String> b = new ArrayList<>();
        l = getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logSlowQuery(Duration.ofSeconds(1), a::add, () -> true)
                .logSlowQuery(Duration.ofSeconds(1), b::add, () -> true).build(), QueryLoggingListener.class);
        this.ctx.setElapsedTime(Duration.ofSeconds(5));
        l.afterQuery(this.ctx);
        assertThat(a).isEmpty();
        assertThat(b).hasSize(1);

        SlowQueryLoggingListener s = getAndVerifyListener(ProxyDataSourceBuilder.create(DS).logSlowQueryDuringExecution(Duration.ofSeconds(1))
                .logSlowQueryDuringExecution(Duration.ofSeconds(5)).build(), SlowQueryLoggingListener.class);
        assertThat(s.getThreshold()).isEqualTo(Duration.ofSeconds(5));
    }


    private static List<ProxyDataSourceListener> listeners(ProxyConfig proxyConfig) {
        return ((CompositeProxyDataSourceListener) proxyConfig.getListener()).getListeners();
    }

    @SuppressWarnings("unchecked")
    private <T extends ProxyDataSourceListener> T getAndVerifyListener(DataSource ds, Class<T> listenerClass) {
        List<ProxyDataSourceListener> listeners = listeners(config(ds));
        assertThat(listeners).hasSize(1);

        ProxyDataSourceListener target = listeners.get(0);
        assertThat(target).isInstanceOf(listenerClass);

        return (T) target;
    }

    @Test
    void jdbcProxyFactory() {
        DataSource ds;

        ds = ProxyDataSourceBuilder.create(DS).build();
        assertThat(config(ds).getJdbcProxyFactory()).as("Default one should be used").isSameAs(JdbcProxyFactory.DEFAULT);

        JdbcProxyFactory proxyFactory = mock(JdbcProxyFactory.class);
        when(proxyFactory.createProxy(any(), any(), any(), any(Class[].class)))
                .thenAnswer(inv -> JdbcProxyFactory.DEFAULT.createProxy(inv.getArgument(0), inv.getArgument(1),
                        inv.getArgument(2), (Class<?>[]) inv.getRawArguments()[3]));
        ds = ProxyDataSourceBuilder.create(DS).jdbcProxyFactory(proxyFactory).build();
        assertThat(config(ds).getJdbcProxyFactory()).isSameAs(proxyFactory);
    }

    @Test
    void connectionIdManager() {
        DataSource ds1 = ProxyDataSourceBuilder.create(DS).build();
        DataSource ds2 = ProxyDataSourceBuilder.create(DS).build();
        assertThat(config(ds1).getConnectionIdManager()).as("new instance should be created").isNotSameAs(config(ds2).getConnectionIdManager());

        ConnectionIdManager connectionIdManager = mock(ConnectionIdManager.class);
        DataSource ds = ProxyDataSourceBuilder.create(DS).connectionIdManager(connectionIdManager).build();
        assertThat(config(ds).getConnectionIdManager()).isSameAs(connectionIdManager);
    }

    @Test
    void countListener() {
        QueryCountListener listener = getAndVerifyListener(ProxyDataSourceBuilder.create(DS).countQuery().build(), QueryCountListener.class);
        assertThat(listener.getCounter()).isNull();
        assertThat(listener.getQueryTypeDetector().detect("select 1")).isEqualTo(QueryType.SELECT);

        DataSourceQueryCounter counter = new DataSourceQueryCounter();
        QueryTypeDetector detector = q -> QueryType.OTHER;
        listener = getAndVerifyListener(ProxyDataSourceBuilder.create(DS).countQuery(counter).queryTypeDetector(detector).build(), QueryCountListener.class);
        assertThat(listener.getCounter()).isSameAs(counter);
        assertThat(listener.getQueryTypeDetector()).isSameAs(detector);
    }

    @Test
    void tracingListener() {

        DataSource ds;
        TracingMethodListener listener;

        // default strategy
        ds = ProxyDataSourceBuilder.create(DS).traceMethods().build();
        listener = getAndVerifyListener(ds, TracingMethodListener.class);

        assertThat(listener).as("default tracing listener").isNotNull();

        // with message consumer
        TracingMethodListener.TracingMessageConsumer consumer = mock(TracingMethodListener.TracingMessageConsumer.class);

        ds = ProxyDataSourceBuilder.create(DS).traceMethods(consumer).build();
        listener = getAndVerifyListener(ds, TracingMethodListener.class);
        assertThat(listener.getTracingMessageConsumer()).as("tracing listener with message consumer")
                .isNotNull()
                .isSameAs(consumer);

        // with tracing condition
        TracingMethodListener.TracingCondition condition = mock(TracingMethodListener.TracingCondition.class);

        ds = ProxyDataSourceBuilder.create(DS).traceMethodsWhen(condition).build();
        listener = getAndVerifyListener(ds, TracingMethodListener.class);
        assertThat(listener.getTracingCondition()).as("tracing listener with tracing condition")
                .isNotNull()
                .isSameAs(condition);

        // with message consumer and tracing condition
        ds = ProxyDataSourceBuilder.create(DS).traceMethodsWhen(condition, consumer).build();
        listener = getAndVerifyListener(ds, TracingMethodListener.class);
        assertThat(listener.getTracingMessageConsumer()).as("tracing listener with tracing condition and message consumer")
                .isNotNull()
                .isSameAs(consumer);
        assertThat(listener.getTracingCondition()).as("tracing listener with tracing condition and message consumer")
                .isNotNull()
                .isSameAs(condition);

    }

    @Test
    void buildListener() {
        DataSource ds;

        ProxyDataSourceListener listener1 = mock(ProxyDataSourceListener.class);
        ProxyDataSourceListener listener2 = mock(ProxyDataSourceListener.class);

        // single listener
        ds = ProxyDataSourceBuilder.create(DS).listener(listener1).build();
        assertThat(listeners(config(ds))).containsExactly(listener1);

        // multiple listeners, in registration order
        ds = ProxyDataSourceBuilder.create(DS).listener(listener1).listener(listener2).build();
        assertThat(listeners(config(ds))).containsExactly(listener1, listener2);
    }

    @Test
    void consumerShortcutsForMethod() {
        final AtomicBoolean before = new AtomicBoolean();
        final AtomicBoolean after = new AtomicBoolean();
        DataSource ds = ProxyDataSourceBuilder.create(DS)
                .beforeMethod(ctx -> before.set(true))
                .afterMethod(ctx -> after.set(true))
                .build();
        ProxyDataSourceListener listener = config(ds).getListener();
        // getProxyConfig() on the DataSource proxy is itself a proxied call and fires both shortcuts
        before.set(false);
        after.set(false);
        listener.beforeMethod(null);
        assertThat(before).isTrue();
        assertThat(after).isFalse();
        listener.afterMethod(null);
        assertThat(after).isTrue();
    }

    @Test
    void consumerShortcutForEachResultRow() {
        final AtomicBoolean called = new AtomicBoolean();
        DataSource ds = ProxyDataSourceBuilder.create(DS)
                .eachResultRow(ctx -> called.set(true))
                .build();
        config(ds).getListener().eachResultRow(null);
        assertThat(called).isTrue();
    }

    @Test
    void consumerShortcutsForQuery() {
        final AtomicBoolean before = new AtomicBoolean();
        final AtomicBoolean after = new AtomicBoolean();
        DataSource ds = ProxyDataSourceBuilder.create(DS)
                .beforeQuery(ctx -> before.set(true))
                .afterQuery(ctx -> after.set(true))
                .build();
        ProxyDataSourceListener listener = config(ds).getListener();
        listener.beforeQuery(null);
        assertThat(before).isTrue();
        assertThat(after).isFalse();
        listener.afterQuery(null);
        assertThat(after).isTrue();
    }

    @Test
    void buildJdbcLifecycleEventListener() {
        DataSource ds;

        JdbcLifecycleEventListener listener = mock(JdbcLifecycleEventListener.class);

        ds = ProxyDataSourceBuilder.create(DS).listener(JdbcLifecycleEventListener.asListener(listener)).build();
        JdbcLifecycleEventExecutionListener executionListener = getAndVerifyListener(ds, JdbcLifecycleEventExecutionListener.class);

        JdbcLifecycleEventListener eventListener = executionListener.getDelegate();
        assertThat(eventListener).isSameAs(listener);
    }


    @Test
    void proxyResultSet() {
        DataSource ds;
        ResultSetProxyHandlerFactory factory = mock(ResultSetProxyHandlerFactory.class);

        // default
        ds = ProxyDataSourceBuilder.create(DS).build();
        assertThat(config(ds).isResultSetProxyEnabled()).isFalse();

        // with default proxy handler factory
        ds = ProxyDataSourceBuilder.create(DS).proxyResultSet().build();
        assertThat(config(ds).isResultSetProxyEnabled()).isTrue();
        assertThat(config(ds).getResultSetProxyHandlerFactory()).isSameAs(ResultSetProxyHandlerFactory.DEFAULT);

        // with proxy factory
        ds = ProxyDataSourceBuilder.create(DS).proxyResultSet(factory).build();
        assertThat(config(ds).isResultSetProxyEnabled()).isTrue();
        assertThat(config(ds).getResultSetProxyHandlerFactory()).isSameAs(factory);

        // with repeatable read proxy factory
        ds = ProxyDataSourceBuilder.create(DS).repeatableReadResultSet().build();
        assertThat(config(ds).isResultSetProxyEnabled()).isTrue();
        assertThat(config(ds).getResultSetProxyHandlerFactory()).isSameAs(ResultSetProxyHandlerFactory.REPEATABLE_READ);

    }

    @Test
    void proxyGeneratedKeys() {
        DataSource ds;
        ResultSetProxyHandlerFactory factory = mock(ResultSetProxyHandlerFactory.class);

        // default
        ds = ProxyDataSourceBuilder.create(DS).build();
        assertThat(config(ds).isAutoRetrieveGeneratedKeys()).isFalse();
        assertThat(config(ds).isGeneratedKeysProxyEnabled()).isFalse();

        // with default proxy handler factory
        ds = ProxyDataSourceBuilder.create(DS).proxyGeneratedKeys().build();
        assertThat(config(ds).isGeneratedKeysProxyEnabled()).isTrue();
        assertThat(config(ds).isAutoRetrieveGeneratedKeys()).isFalse();
        assertThat(config(ds).getGeneratedKeysProxyHandlerFactory()).isSameAs(ResultSetProxyHandlerFactory.DEFAULT);

        // with proxy factory
        ds = ProxyDataSourceBuilder.create(DS).proxyGeneratedKeys(factory).build();
        assertThat(config(ds).isGeneratedKeysProxyEnabled()).isTrue();
        assertThat(config(ds).isAutoRetrieveGeneratedKeys()).isFalse();
        assertThat(config(ds).getGeneratedKeysProxyHandlerFactory()).isSameAs(factory);

        // with repeatable read proxy factory
        ds = ProxyDataSourceBuilder.create(DS).repeatableReadGeneratedKeys().build();
        assertThat(config(ds).isGeneratedKeysProxyEnabled()).isTrue();
        assertThat(config(ds).isAutoRetrieveGeneratedKeys()).isFalse();
        assertThat(config(ds).getGeneratedKeysProxyHandlerFactory()).isSameAs(ResultSetProxyHandlerFactory.REPEATABLE_READ);

    }

    @Test
    void autoRetrievalGeneratedKeys() {
        DataSource ds;
        ResultSetProxyHandlerFactory factory = mock(ResultSetProxyHandlerFactory.class);

        // default
        ds = ProxyDataSourceBuilder.create(DS).build();
        assertThat(config(ds).isAutoRetrieveGeneratedKeys()).isFalse();
        assertThat(config(ds).isAutoCloseGeneratedKeys()).isFalse();
        assertThat(config(ds).isGeneratedKeysProxyEnabled()).isFalse();

        // set true
        ds = ProxyDataSourceBuilder.create(DS).autoRetrieveGeneratedKeys(true).build();
        assertThat(config(ds).isAutoRetrieveGeneratedKeys()).isTrue();
        assertThat(config(ds).isAutoCloseGeneratedKeys()).isTrue();
        assertThat(config(ds).isGeneratedKeysProxyEnabled()).isFalse();

        // set false
        ds = ProxyDataSourceBuilder.create(DS).autoRetrieveGeneratedKeys(false).build();
        assertThat(config(ds).isAutoRetrieveGeneratedKeys()).isTrue();
        assertThat(config(ds).isAutoCloseGeneratedKeys()).isFalse();
        assertThat(config(ds).isGeneratedKeysProxyEnabled()).isFalse();


        // with proxy factory
        ds = ProxyDataSourceBuilder.create(DS).autoRetrieveGeneratedKeys(true, factory).build();
        assertThat(config(ds).isAutoRetrieveGeneratedKeys()).isTrue();
        assertThat(config(ds).isAutoCloseGeneratedKeys()).isTrue();
        assertThat(config(ds).isGeneratedKeysProxyEnabled()).isTrue();
        assertThat(config(ds).getGeneratedKeysProxyHandlerFactory()).isSameAs(factory);

        ds = ProxyDataSourceBuilder.create(DS).autoRetrieveGeneratedKeys(false, factory).build();
        assertThat(config(ds).isAutoRetrieveGeneratedKeys()).isTrue();
        assertThat(config(ds).isAutoCloseGeneratedKeys()).isFalse();
        assertThat(config(ds).isGeneratedKeysProxyEnabled()).isTrue();
        assertThat(config(ds).getGeneratedKeysProxyHandlerFactory()).isSameAs(factory);

        // with repeatable read proxy factory
        ds = ProxyDataSourceBuilder.create(DS).autoRetrieveGeneratedKeysWithRepeatableReadProxy(true).build();
        assertThat(config(ds).isAutoRetrieveGeneratedKeys()).isTrue();
        assertThat(config(ds).isAutoCloseGeneratedKeys()).isTrue();
        assertThat(config(ds).isGeneratedKeysProxyEnabled()).isTrue();
        assertThat(config(ds).getGeneratedKeysProxyHandlerFactory()).isSameAs(ResultSetProxyHandlerFactory.REPEATABLE_READ);

        ds = ProxyDataSourceBuilder.create(DS).autoRetrieveGeneratedKeysWithRepeatableReadProxy(false).build();
        assertThat(config(ds).isAutoRetrieveGeneratedKeys()).isTrue();
        assertThat(config(ds).isAutoCloseGeneratedKeys()).isFalse();
        assertThat(config(ds).isGeneratedKeysProxyEnabled()).isTrue();
        assertThat(config(ds).getGeneratedKeysProxyHandlerFactory()).isSameAs(ResultSetProxyHandlerFactory.REPEATABLE_READ);

    }

    @Test
    void autoRetrievalGeneratedKeysForBatch() {
        DataSource ds;

        // default
        ds = ProxyDataSourceBuilder.create(DS).build();
        assertThat(config(ds).isRetrieveGeneratedKeysForBatchStatement()).isFalse();
        assertThat(config(ds).isRetrieveGeneratedKeysForBatchPreparedOrCallable()).isTrue();

        // set true
        ds = ProxyDataSourceBuilder.create(DS)
                .retrieveGeneratedKeysForBatch(true, true)
                .build();
        assertThat(config(ds).isRetrieveGeneratedKeysForBatchStatement()).isTrue();
        assertThat(config(ds).isRetrieveGeneratedKeysForBatchPreparedOrCallable()).isTrue();


        // set false
        ds = ProxyDataSourceBuilder.create(DS)
                .retrieveGeneratedKeysForBatch(false, false)
                .build();
        assertThat(config(ds).isRetrieveGeneratedKeysForBatchStatement()).isFalse();
        assertThat(config(ds).isRetrieveGeneratedKeysForBatchPreparedOrCallable()).isFalse();

    }

    @Test
    void buildReturnsProxyCarryingConfig() {
        DataSource original = mock(DataSource.class);
        DataSource proxy = ProxyDataSourceBuilder.create(original).build();
        assertThat(proxy).isInstanceOf(ProxyJdbcObject.class);
        Object target = ((ProxyJdbcObject) proxy).getTarget();
        assertThat(target).isInstanceOf(DataSource.class).isSameAs(original);
    }

    @Test
    void isolationRetrieval() {
        DataSource proxy = ProxyDataSourceBuilder.create(DS).build();
        assertThat(proxy).isInstanceOf(ProxyJdbcObject.class);
        ProxyConfig proxyConfig = ((ProxyJdbcObject) proxy).getProxyConfig();
        assertThat(proxyConfig.isRetrieveIsolationLevel()).as("Default isolation retrieval").isFalse();

        proxy = ProxyDataSourceBuilder.create(DS).retrieveIsolation().build();
        proxyConfig = ((ProxyJdbcObject) proxy).getProxyConfig();
        assertThat(proxyConfig.isRetrieveIsolationLevel()).isTrue();
    }

    @Test
    void interceptorReachesProxyConfig() {
        JdbcInterceptor a = invocation -> invocation.proceed();
        JdbcInterceptor b = invocation -> invocation.proceed();
        DataSource ds = ProxyDataSourceBuilder.create(DS).interceptor(a).interceptor(b).build();
        assertThat(config(ds).getInterceptors()).containsExactly(a, b);
    }

}
