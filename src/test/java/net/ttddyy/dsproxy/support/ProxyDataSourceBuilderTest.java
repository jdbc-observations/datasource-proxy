package net.ttddyy.dsproxy.support;

import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.ConnectionIdManager;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.proxy.CompositeProxyDataSourceListener;
import net.ttddyy.dsproxy.proxy.MutableQueryExecutionContext;
import net.ttddyy.dsproxy.DataSourceQueryCounter;
import net.ttddyy.dsproxy.QueryCountListener;
import net.ttddyy.dsproxy.QueryType;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.QueryTypeDetector;
import net.ttddyy.dsproxy.listener.TracingMethodListener;
import net.ttddyy.dsproxy.listener.lifecycle.JdbcLifecycleEventExecutionListener;
import net.ttddyy.dsproxy.listener.lifecycle.JdbcLifecycleEventListener;
import net.ttddyy.dsproxy.listener.logging.LogFixtures;
import net.ttddyy.dsproxy.listener.logging.QueryLogFormatter;
import net.ttddyy.dsproxy.listener.logging.QueryLoggingListener;
import net.ttddyy.dsproxy.listener.logging.RecordingSystemLogger;
import net.ttddyy.dsproxy.listener.logging.SlowQueryLoggingListener;
import net.ttddyy.dsproxy.proxy.JdbcProxyFactory;
import net.ttddyy.dsproxy.proxy.ProxyConfig;
import net.ttddyy.dsproxy.proxy.ProxyJdbcObject;
import net.ttddyy.dsproxy.proxy.RepeatableReadResultSetProxyLogicFactory;
import net.ttddyy.dsproxy.proxy.ResultSetProxyLogicFactory;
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

/**
 * @author Tadaya Tsuyukubo
 */
class ProxyDataSourceBuilderTest {


    private final MutableQueryExecutionContext ctx = LogFixtures.prepared();

    @Test
    void logQueryVariants() {
        QueryLoggingListener l = getAndVerifyListener(ProxyDataSourceBuilder.create().logQuery().build(), QueryLoggingListener.class);
        assertThat(l.getFormatter().apply(ctx)).isEqualTo(QueryLogFormatter.defaults().format(ctx));

        List<String> out = new ArrayList<>();
        l = getAndVerifyListener(ProxyDataSourceBuilder.create().logQuery(out::add, () -> true).build(), QueryLoggingListener.class);
        l.afterQuery(ctx);
        assertThat(out).hasSize(1);

        RecordingSystemLogger rec = new RecordingSystemLogger("q", Level.TRACE);
        l = getAndVerifyListener(ProxyDataSourceBuilder.create().logQuery(rec, Level.INFO).build(), QueryLoggingListener.class);
        l.afterQuery(ctx);
        assertThat(rec.messages).singleElement().asString().startsWith("INFO Name:");

        getAndVerifyListener(ProxyDataSourceBuilder.create().logQueryToSysOut().build(), QueryLoggingListener.class);
    }

    @Test
    void logSlowQueryVariants() {
        Duration threshold = Duration.ofSeconds(2);
        SlowQueryLoggingListener s = getAndVerifyListener(ProxyDataSourceBuilder.create().logSlowQuery(threshold).build(), SlowQueryLoggingListener.class);
        assertThat(s.getThreshold()).isEqualTo(threshold);

        s = getAndVerifyListener(ProxyDataSourceBuilder.create().logSlowQuery(threshold, new RecordingSystemLogger("s", Level.TRACE), Level.WARNING).build(), SlowQueryLoggingListener.class);
        assertThat(s.getThreshold()).isEqualTo(threshold);

        List<String> out = new ArrayList<>();
        s = getAndVerifyListener(ProxyDataSourceBuilder.create().logSlowQuery(threshold, out::add, () -> true).build(), SlowQueryLoggingListener.class);
        assertThat(s.getThreshold()).isEqualTo(threshold);

        s = getAndVerifyListener(ProxyDataSourceBuilder.create().logSlowQueryToSysOut(threshold).build(), SlowQueryLoggingListener.class);
        assertThat(s.getThreshold()).isEqualTo(threshold);

        assertThatThrownBy(() -> ProxyDataSourceBuilder.create().logSlowQuery(Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void queryLogFormatterAppliesToBoth() {
        QueryLogFormatter json = QueryLogFormatter.json();

        ProxyDataSource ds = ProxyDataSourceBuilder.create().queryLogFormatter(json).logQuery().logSlowQuery(Duration.ofSeconds(1)).build();
        assertBothUse(ds, json);

        // order of calls does not matter
        ds = ProxyDataSourceBuilder.create().logQuery().logSlowQuery(Duration.ofSeconds(1)).queryLogFormatter(json).build();
        assertBothUse(ds, json);
    }

    private static void assertBothUse(ProxyDataSource ds, QueryLogFormatter expected) {
        List<ProxyDataSourceListener> listeners = listeners(ds.getProxyConfig());
        assertThat(listeners).hasSize(2);
        assertThat(((QueryLoggingListener) listeners.get(0)).getFormatter()).isSameAs(expected);
        assertThat(((SlowQueryLoggingListener) listeners.get(1)).getFormatter()).isSameAs(expected);
    }

    @Test
    void secondLogCallReplacesFirst() {
        List<String> first = new ArrayList<>();
        QueryLoggingListener l = getAndVerifyListener(ProxyDataSourceBuilder.create().logQuery(first::add, () -> true).logQueryToSysOut().build(), QueryLoggingListener.class);
        l.afterQuery(ctx);
        assertThat(first).isEmpty();

        SlowQueryLoggingListener s = getAndVerifyListener(ProxyDataSourceBuilder.create().logSlowQuery(Duration.ofSeconds(1)).logSlowQuery(Duration.ofSeconds(5)).build(), SlowQueryLoggingListener.class);
        assertThat(s.getThreshold()).isEqualTo(Duration.ofSeconds(5));
    }


    private static List<ProxyDataSourceListener> listeners(ProxyConfig proxyConfig) {
        return ((CompositeProxyDataSourceListener) proxyConfig.getListener()).getListeners();
    }

    @SuppressWarnings("unchecked")
    private <T extends ProxyDataSourceListener> T getAndVerifyListener(ProxyDataSource ds, Class<T> listenerClass) {
        List<ProxyDataSourceListener> listeners = listeners(ds.getProxyConfig());
        assertThat(listeners).hasSize(1);

        ProxyDataSourceListener target = listeners.get(0);
        assertThat(target).isInstanceOf(listenerClass);

        return (T) target;
    }

    @Test
    void jdbcProxyFactory() {
        ProxyDataSource ds;

        ds = ProxyDataSourceBuilder.create().build();
        assertThat(ds.getProxyConfig().getJdbcProxyFactory()).as("Default one should be used").isSameAs(JdbcProxyFactory.DEFAULT);

        JdbcProxyFactory proxyFactory = mock(JdbcProxyFactory.class);
        ds = ProxyDataSourceBuilder.create().jdbcProxyFactory(proxyFactory).build();
        assertThat(ds.getProxyConfig().getJdbcProxyFactory()).isSameAs(proxyFactory);
    }

    @Test
    void connectionIdManager() {
        ProxyDataSource ds1 = ProxyDataSourceBuilder.create().build();
        ProxyDataSource ds2 = ProxyDataSourceBuilder.create().build();
        assertThat(ds1.getConnectionIdManager()).as("new instance should be created").isNotSameAs(ds2.getConnectionIdManager());

        ConnectionIdManager connectionIdManager = mock(ConnectionIdManager.class);
        ProxyDataSource ds = ProxyDataSourceBuilder.create().connectionIdManager(connectionIdManager).build();
        assertThat(ds.getProxyConfig().getConnectionIdManager()).isSameAs(connectionIdManager);
    }

    @Test
    void countListener() {
        QueryCountListener listener = getAndVerifyListener(ProxyDataSourceBuilder.create().countQuery().build(), QueryCountListener.class);
        assertThat(listener.getCounter()).isNull();
        assertThat(listener.getQueryTypeDetector().detect("select 1")).isEqualTo(QueryType.SELECT);

        DataSourceQueryCounter counter = new DataSourceQueryCounter();
        QueryTypeDetector detector = q -> QueryType.OTHER;
        listener = getAndVerifyListener(ProxyDataSourceBuilder.create().countQuery(counter).queryTypeDetector(detector).build(), QueryCountListener.class);
        assertThat(listener.getCounter()).isSameAs(counter);
        assertThat(listener.getQueryTypeDetector()).isSameAs(detector);
    }

    @Test
    void tracingListener() {

        ProxyDataSource ds;
        TracingMethodListener listener;

        // default strategy
        ds = ProxyDataSourceBuilder.create().traceMethods().build();
        listener = getAndVerifyListener(ds, TracingMethodListener.class);

        assertThat(listener).as("default tracing listener").isNotNull();

        // with message consumer
        TracingMethodListener.TracingMessageConsumer consumer = mock(TracingMethodListener.TracingMessageConsumer.class);

        ds = ProxyDataSourceBuilder.create().traceMethods(consumer).build();
        listener = getAndVerifyListener(ds, TracingMethodListener.class);
        assertThat(listener.getTracingMessageConsumer()).as("tracing listener with message consumer")
                .isNotNull()
                .isSameAs(consumer);

        // with tracing condition
        TracingMethodListener.TracingCondition condition = mock(TracingMethodListener.TracingCondition.class);

        ds = ProxyDataSourceBuilder.create().traceMethodsWhen(condition).build();
        listener = getAndVerifyListener(ds, TracingMethodListener.class);
        assertThat(listener.getTracingCondition()).as("tracing listener with tracing condition")
                .isNotNull()
                .isSameAs(condition);

        // with message consumer and tracing condition
        ds = ProxyDataSourceBuilder.create().traceMethodsWhen(condition, consumer).build();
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
        ProxyDataSource ds;

        ProxyDataSourceListener listener1 = mock(ProxyDataSourceListener.class);
        ProxyDataSourceListener listener2 = mock(ProxyDataSourceListener.class);

        // single listener
        ds = ProxyDataSourceBuilder.create().listener(listener1).build();
        assertThat(listeners(ds.getProxyConfig())).containsExactly(listener1);

        // multiple listeners, in registration order
        ds = ProxyDataSourceBuilder.create().listener(listener1).listener(listener2).build();
        assertThat(listeners(ds.getProxyConfig())).containsExactly(listener1, listener2);
    }

    @Test
    void consumerShortcutsForMethod() {
        final AtomicBoolean before = new AtomicBoolean();
        final AtomicBoolean after = new AtomicBoolean();
        ProxyDataSource ds = ProxyDataSourceBuilder.create()
                .beforeMethod(ctx -> before.set(true))
                .afterMethod(ctx -> after.set(true))
                .build();
        ProxyDataSourceListener listener = ds.getProxyConfig().getListener();
        listener.beforeMethod(null);
        assertThat(before).isTrue();
        assertThat(after).isFalse();
        listener.afterMethod(null);
        assertThat(after).isTrue();
    }

    @Test
    void consumerShortcutForEachResultRow() {
        final AtomicBoolean called = new AtomicBoolean();
        ProxyDataSource ds = ProxyDataSourceBuilder.create()
                .eachResultRow(ctx -> called.set(true))
                .build();
        ds.getProxyConfig().getListener().eachResultRow(null);
        assertThat(called).isTrue();
    }

    @Test
    void consumerShortcutsForQuery() {
        final AtomicBoolean before = new AtomicBoolean();
        final AtomicBoolean after = new AtomicBoolean();
        ProxyDataSource ds = ProxyDataSourceBuilder.create()
                .beforeQuery(ctx -> before.set(true))
                .afterQuery(ctx -> after.set(true))
                .build();
        ProxyDataSourceListener listener = ds.getProxyConfig().getListener();
        listener.beforeQuery(null);
        assertThat(before).isTrue();
        assertThat(after).isFalse();
        listener.afterQuery(null);
        assertThat(after).isTrue();
    }

    @Test
    void buildJdbcLifecycleEventListener() {
        ProxyDataSource ds;

        JdbcLifecycleEventListener listener = mock(JdbcLifecycleEventListener.class);

        ds = ProxyDataSourceBuilder.create().listener(JdbcLifecycleEventListener.asListener(listener)).build();
        JdbcLifecycleEventExecutionListener executionListener = getAndVerifyListener(ds, JdbcLifecycleEventExecutionListener.class);

        JdbcLifecycleEventListener eventListener = executionListener.getDelegate();
        assertThat(eventListener).isSameAs(listener);
    }


    @Test
    void proxyResultSet() {
        ProxyDataSource ds;
        ResultSetProxyLogicFactory factory = mock(ResultSetProxyLogicFactory.class);

        // default
        ds = ProxyDataSourceBuilder.create().build();
        assertThat(ds.getProxyConfig().isResultSetProxyEnabled()).isFalse();

        // with default proxy logic factory
        ds = ProxyDataSourceBuilder.create().proxyResultSet().build();
        assertThat(ds.getProxyConfig().isResultSetProxyEnabled()).isTrue();
        assertThat(ds.getProxyConfig().getResultSetProxyLogicFactory()).isSameAs(ResultSetProxyLogicFactory.DEFAULT);

        // with proxy factory
        ds = ProxyDataSourceBuilder.create().proxyResultSet(factory).build();
        assertThat(ds.getProxyConfig().isResultSetProxyEnabled()).isTrue();
        assertThat(ds.getProxyConfig().getResultSetProxyLogicFactory()).isSameAs(factory);

        // with repeatable read proxy factory
        ds = ProxyDataSourceBuilder.create().repeatableReadResultSet().build();
        assertThat(ds.getProxyConfig().isResultSetProxyEnabled()).isTrue();
        assertThat(ds.getProxyConfig().getResultSetProxyLogicFactory()).isInstanceOf(RepeatableReadResultSetProxyLogicFactory.class);

    }

    @Test
    void proxyGeneratedKeys() {
        ProxyDataSource ds;
        ResultSetProxyLogicFactory factory = mock(ResultSetProxyLogicFactory.class);

        // default
        ds = ProxyDataSourceBuilder.create().build();
        assertThat(ds.getProxyConfig().isAutoRetrieveGeneratedKeys()).isFalse();
        assertThat(ds.getProxyConfig().isGeneratedKeysProxyEnabled()).isFalse();

        // with default proxy logic factory
        ds = ProxyDataSourceBuilder.create().proxyGeneratedKeys().build();
        assertThat(ds.getProxyConfig().isGeneratedKeysProxyEnabled()).isTrue();
        assertThat(ds.getProxyConfig().isAutoRetrieveGeneratedKeys()).isFalse();
        assertThat(ds.getProxyConfig().getGeneratedKeysProxyLogicFactory()).isSameAs(ResultSetProxyLogicFactory.DEFAULT);

        // with proxy factory
        ds = ProxyDataSourceBuilder.create().proxyGeneratedKeys(factory).build();
        assertThat(ds.getProxyConfig().isGeneratedKeysProxyEnabled()).isTrue();
        assertThat(ds.getProxyConfig().isAutoRetrieveGeneratedKeys()).isFalse();
        assertThat(ds.getProxyConfig().getGeneratedKeysProxyLogicFactory()).isSameAs(factory);

        // with repeatable read proxy factory
        ds = ProxyDataSourceBuilder.create().repeatableReadGeneratedKeys().build();
        assertThat(ds.getProxyConfig().isGeneratedKeysProxyEnabled()).isTrue();
        assertThat(ds.getProxyConfig().isAutoRetrieveGeneratedKeys()).isFalse();
        assertThat(ds.getProxyConfig().getGeneratedKeysProxyLogicFactory()).isInstanceOf(RepeatableReadResultSetProxyLogicFactory.class);

    }

    @Test
    void autoRetrievalGeneratedKeys() {
        ProxyDataSource ds;
        ResultSetProxyLogicFactory factory = mock(ResultSetProxyLogicFactory.class);

        // default
        ds = ProxyDataSourceBuilder.create().build();
        assertThat(ds.getProxyConfig().isAutoRetrieveGeneratedKeys()).isFalse();
        assertThat(ds.getProxyConfig().isAutoCloseGeneratedKeys()).isFalse();
        assertThat(ds.getProxyConfig().isGeneratedKeysProxyEnabled()).isFalse();

        // set true
        ds = ProxyDataSourceBuilder.create().autoRetrieveGeneratedKeys(true).build();
        assertThat(ds.getProxyConfig().isAutoRetrieveGeneratedKeys()).isTrue();
        assertThat(ds.getProxyConfig().isAutoCloseGeneratedKeys()).isTrue();
        assertThat(ds.getProxyConfig().isGeneratedKeysProxyEnabled()).isFalse();

        // set false
        ds = ProxyDataSourceBuilder.create().autoRetrieveGeneratedKeys(false).build();
        assertThat(ds.getProxyConfig().isAutoRetrieveGeneratedKeys()).isTrue();
        assertThat(ds.getProxyConfig().isAutoCloseGeneratedKeys()).isFalse();
        assertThat(ds.getProxyConfig().isGeneratedKeysProxyEnabled()).isFalse();


        // with proxy factory
        ds = ProxyDataSourceBuilder.create().autoRetrieveGeneratedKeys(true, factory).build();
        assertThat(ds.getProxyConfig().isAutoRetrieveGeneratedKeys()).isTrue();
        assertThat(ds.getProxyConfig().isAutoCloseGeneratedKeys()).isTrue();
        assertThat(ds.getProxyConfig().isGeneratedKeysProxyEnabled()).isTrue();
        assertThat(ds.getProxyConfig().getGeneratedKeysProxyLogicFactory()).isSameAs(factory);

        ds = ProxyDataSourceBuilder.create().autoRetrieveGeneratedKeys(false, factory).build();
        assertThat(ds.getProxyConfig().isAutoRetrieveGeneratedKeys()).isTrue();
        assertThat(ds.getProxyConfig().isAutoCloseGeneratedKeys()).isFalse();
        assertThat(ds.getProxyConfig().isGeneratedKeysProxyEnabled()).isTrue();
        assertThat(ds.getProxyConfig().getGeneratedKeysProxyLogicFactory()).isSameAs(factory);

        // with repeatable read proxy factory
        ds = ProxyDataSourceBuilder.create().autoRetrieveGeneratedKeysWithRepeatableReadProxy(true).build();
        assertThat(ds.getProxyConfig().isAutoRetrieveGeneratedKeys()).isTrue();
        assertThat(ds.getProxyConfig().isAutoCloseGeneratedKeys()).isTrue();
        assertThat(ds.getProxyConfig().isGeneratedKeysProxyEnabled()).isTrue();
        assertThat(ds.getProxyConfig().getGeneratedKeysProxyLogicFactory()).isInstanceOf(RepeatableReadResultSetProxyLogicFactory.class);

        ds = ProxyDataSourceBuilder.create().autoRetrieveGeneratedKeysWithRepeatableReadProxy(false).build();
        assertThat(ds.getProxyConfig().isAutoRetrieveGeneratedKeys()).isTrue();
        assertThat(ds.getProxyConfig().isAutoCloseGeneratedKeys()).isFalse();
        assertThat(ds.getProxyConfig().isGeneratedKeysProxyEnabled()).isTrue();
        assertThat(ds.getProxyConfig().getGeneratedKeysProxyLogicFactory()).isInstanceOf(RepeatableReadResultSetProxyLogicFactory.class);

    }

    @Test
    void autoRetrievalGeneratedKeysForBatch() {
        ProxyDataSource ds;

        // default
        ds = ProxyDataSourceBuilder.create().build();
        assertThat(ds.getProxyConfig().isRetrieveGeneratedKeysForBatchStatement()).isFalse();
        assertThat(ds.getProxyConfig().isRetrieveGeneratedKeysForBatchPreparedOrCallable()).isTrue();

        // set true
        ds = ProxyDataSourceBuilder.create()
                .retrieveGeneratedKeysForBatch(true, true)
                .build();
        assertThat(ds.getProxyConfig().isRetrieveGeneratedKeysForBatchStatement()).isTrue();
        assertThat(ds.getProxyConfig().isRetrieveGeneratedKeysForBatchPreparedOrCallable()).isTrue();


        // set false
        ds = ProxyDataSourceBuilder.create()
                .retrieveGeneratedKeysForBatch(false, false)
                .build();
        assertThat(ds.getProxyConfig().isRetrieveGeneratedKeysForBatchStatement()).isFalse();
        assertThat(ds.getProxyConfig().isRetrieveGeneratedKeysForBatchPreparedOrCallable()).isFalse();

    }

    @Test
    void buildProxy() {
        DataSource original = mock(DataSource.class);
        DataSource proxy = ProxyDataSourceBuilder.create(original).buildProxy();
        assertThat(proxy).isInstanceOf(ProxyJdbcObject.class);
        Object target = ((ProxyJdbcObject) proxy).getTarget();
        assertThat(target).isInstanceOf(DataSource.class).isSameAs(original);
    }

    @Test
    void isolationRetrieval() {
        DataSource proxy = ProxyDataSourceBuilder.create().buildProxy();
        assertThat(proxy).isInstanceOf(ProxyJdbcObject.class);
        ProxyConfig proxyConfig = ((ProxyJdbcObject) proxy).getProxyConfig();
        assertThat(proxyConfig.isRetrieveIsolationLevel()).as("Default isolation retrieval").isFalse();

        proxy = ProxyDataSourceBuilder.create().retrieveIsolation().buildProxy();
        proxyConfig = ((ProxyJdbcObject) proxy).getProxyConfig();
        assertThat(proxyConfig.isRetrieveIsolationLevel()).isTrue();
    }

}
