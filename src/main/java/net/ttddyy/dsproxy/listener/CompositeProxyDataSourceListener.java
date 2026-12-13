package net.ttddyy.dsproxy.listener;

import net.ttddyy.dsproxy.internal.MutableQueryExecutionContext;

import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.ProxyDataSourceListener;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import net.ttddyy.dsproxy.listener.ResultRowContext;
import org.jspecify.annotations.Nullable;


import java.util.Collections;
import java.util.List;
import java.util.ListIterator;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Dispatches callbacks to the listeners. Listeners nest, like servlet filters or Micrometer observation handlers:
 * <ul>
 * <li>{@code beforeQuery} / {@code beforeMethod} run in registration order; {@code afterQuery} / {@code afterMethod}
 * run in reverse registration order. {@code eachResultRow} runs in registration order.
 * <li>A listener's after callback runs if and only if its before callback completed, like Spring's
 * {@code HandlerInterceptor.afterCompletion}. If a before callback throws, the context is marked failed with that
 * exception ({@link MutableQueryExecutionContext#setThrowable}, {@code setSuccess(false)};
 * {@link MethodExecutionContext#setThrowable}), the after callbacks of the listeners whose before callback already ran
 * are called in reverse order, and the exception is rethrown. The JDBC operation does not run.
 * <li>If an after callback throws, the remaining after callbacks still run; the first exception is then rethrown with
 * later ones added as suppressed. During the cleanup above, they are suppressed on the before exception.
 * <li>If {@code eachResultRow} throws, the remaining listeners are skipped and the exception propagates.
 * </ul>
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
public class CompositeProxyDataSourceListener implements ProxyDataSourceListener {

    private final List<ProxyDataSourceListener> listeners;

    public CompositeProxyDataSourceListener(List<ProxyDataSourceListener> listeners) {
        this.listeners = new CopyOnWriteArrayList<>(listeners);
    }

    public List<ProxyDataSourceListener> getListeners() {
        return Collections.unmodifiableList(this.listeners);
    }

    /**
     * Append a listener. Proxies already created with this composite see it too.
     *
     * @param listener listener
     */
    public void add(ProxyDataSourceListener listener) {
        this.listeners.add(listener);
    }

    @Override
    public void beforeQuery(QueryExecutionContext context) {
        runBefore(context, ProxyDataSourceListener::beforeQuery, ProxyDataSourceListener::afterQuery, t -> {
            if (context instanceof MutableQueryExecutionContext mutable) {
                mutable.setThrowable(t);
                mutable.setSuccess(false);
            }
        });
    }

    @Override
    public void afterQuery(QueryExecutionContext context) {
        runAfter(context, ProxyDataSourceListener::afterQuery);
    }

    @Override
    public void beforeMethod(MethodExecutionContext context) {
        runBefore(context, ProxyDataSourceListener::beforeMethod, ProxyDataSourceListener::afterMethod,
                t -> context.setThrowable(t));
    }

    @Override
    public void afterMethod(MethodExecutionContext context) {
        runAfter(context, ProxyDataSourceListener::afterMethod);
    }

    @Override
    public void eachResultRow(ResultRowContext context) {
        for (ProxyDataSourceListener listener : this.listeners) {
            listener.eachResultRow(context);
        }
    }

    // the CopyOnWriteArrayList iterator is a snapshot: before and cleanup see the same listeners
    private <C> void runBefore(C context, BiConsumer<ProxyDataSourceListener, C> before,
            BiConsumer<ProxyDataSourceListener, C> after, Consumer<Throwable> markFailed) {
        ListIterator<ProxyDataSourceListener> it = this.listeners.listIterator();
        while (it.hasNext()) {
            ProxyDataSourceListener listener = it.next();
            try {
                before.accept(listener, context);
            } catch (RuntimeException | Error t) {
                markFailed.accept(t);
                it.previous();  // skip the failing listener
                Throwable failure = callAfter(it, context, after, t);
                throw unchecked(failure != null ? failure : t);  // never null: t is passed in
            }
        }
    }

    private <C> void runAfter(C context, BiConsumer<ProxyDataSourceListener, C> after) {
        // the composite only grows, so the index is valid for the snapshot
        Throwable failure = callAfter(this.listeners.listIterator(this.listeners.size()), context, after, null);
        if (failure != null) {
            throw unchecked(failure);
        }
    }

    // calls after on every listener before the iterator position, in reverse; returns the first failure
    private static <C> @Nullable Throwable callAfter(ListIterator<ProxyDataSourceListener> it, C context,
            BiConsumer<ProxyDataSourceListener, C> after, @Nullable Throwable failure) {
        while (it.hasPrevious()) {
            try {
                after.accept(it.previous(), context);
            } catch (RuntimeException | Error t) {
                if (failure == null) {
                    failure = t;
                } else if (t != failure) {  // a listener may rethrow the context's exception
                    failure.addSuppressed(t);
                }
            }
        }
        return failure;
    }

    // listeners throw only RuntimeException or Error: return the former, throw the latter
    private static RuntimeException unchecked(Throwable t) {
        if (t instanceof RuntimeException r) {
            return r;
        }
        throw (Error) t;
    }

}
