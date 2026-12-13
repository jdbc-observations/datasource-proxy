/**
 * datasource-proxy: proxies JDBC objects to observe and intercept query executions and method calls.
 *
 * <p>Integrations that create proxies with their own mechanism implement
 * {@link net.ttddyy.dsproxy.proxy.JdbcProxyFactory}; the JDK-proxy implementation
 * ({@code net.ttddyy.dsproxy.proxy.jdk}) and {@code net.ttddyy.dsproxy.internal} are not exported.
 */
module net.ttddyy.dsproxy {
    requires transitive java.sql;      // java.sql and javax.sql types are in the API
    requires transitive org.jspecify;  // nullness annotations on the API

    exports net.ttddyy.dsproxy;
    exports net.ttddyy.dsproxy.count;
    exports net.ttddyy.dsproxy.listener;
    exports net.ttddyy.dsproxy.listener.lifecycle;
    exports net.ttddyy.dsproxy.listener.logging;
    exports net.ttddyy.dsproxy.proxy;
    exports net.ttddyy.dsproxy.support;
    exports net.ttddyy.dsproxy.transform;
}
