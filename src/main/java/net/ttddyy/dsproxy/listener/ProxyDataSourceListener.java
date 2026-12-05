package net.ttddyy.dsproxy.listener;

/**
 * Single listener interface for query executions and JDBC API invocations.
 *
 * <p>All callbacks are default no-op methods; implement only what is needed.
 *
 * <p>When several listeners are registered, they nest: before callbacks run in registration order and after callbacks
 * in reverse. A listener can rely on this:
 * <ul>
 * <li>its {@code afterQuery} / {@code afterMethod} runs if and only if its own {@code beforeQuery} /
 * {@code beforeMethod} completed, so it is safe to open a resource (a tracing scope, an MDC entry) in before and close
 * it in after;
 * <li>if a listener registered later throws from its before callback, the JDBC operation does not run and this
 * listener's after callback receives a failed context ({@code isSuccess()} false and {@code getThrowable()} set, or
 * {@code getThrown()} for methods);
 * <li>an exception from another listener's after callback does not skip this listener's after callback.
 * </ul>
 * See {@link net.ttddyy.dsproxy.proxy.CompositeProxyDataSourceListener} for the full rules.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
public interface ProxyDataSourceListener {

    /**
     * Called before a query is executed.
     *
     * @param context query execution context
     */
    default void beforeQuery(QueryExecutionContext context) {
    }

    /**
     * Called after a query is executed.
     *
     * @param context query execution context
     */
    default void afterQuery(QueryExecutionContext context) {
    }

    /**
     * Called before a JDBC API method is invoked.
     *
     * @param context method execution context
     */
    default void beforeMethod(MethodExecutionContext context) {
    }

    /**
     * Called after a JDBC API method is invoked.
     *
     * @param context method execution context
     */
    default void afterMethod(MethodExecutionContext context) {
    }

    /**
     * Called after each row is read from the database, i.e. after a {@code ResultSet#next()} call that returned
     * {@code true} and after {@link #afterMethod(MethodExecutionContext)} for that call.
     *
     * <p>Fires only when ResultSet or generated-keys proxying is enabled
     * ({@code proxyResultSet()} / {@code proxyGeneratedKeys()}), once per row read from the database.
     * An exception thrown here propagates out of {@code next()}.
     *
     * @param context row context
     */
    default void eachResultRow(ResultRowContext context) {
    }

}
