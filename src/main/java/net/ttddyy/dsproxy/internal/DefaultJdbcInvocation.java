package net.ttddyy.dsproxy.internal;

import net.ttddyy.dsproxy.JdbcInterceptor;
import net.ttddyy.dsproxy.JdbcInvocation;
import net.ttddyy.dsproxy.listener.MethodExecutionContext;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;

/**
 * {@link JdbcInvocation} walking the interceptor chain; one instance per driver call.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
public final class DefaultJdbcInvocation implements JdbcInvocation {

    private final List<JdbcInterceptor> interceptors;
    private final Object target;
    private final Method method;
    private final @Nullable Object @Nullable [] args;
    private final MethodExecutionContext methodContext;
    private final @Nullable QueryExecutionContext queryContext;
    private int position;

    public DefaultJdbcInvocation(List<JdbcInterceptor> interceptors, Object target, Method method,
                                 @Nullable Object @Nullable [] args, MethodExecutionContext methodContext,
                                 @Nullable QueryExecutionContext queryContext) {
        this.interceptors = interceptors;
        this.target = target;
        this.method = method;
        this.args = args;
        this.methodContext = methodContext;
        this.queryContext = queryContext;
    }

    @Override
    public @Nullable Object proceed() throws Throwable {
        int current = this.position;
        if (current < this.interceptors.size()) {
            this.position = current + 1;
            try {
                return this.interceptors.get(current).intercept(this);
            } finally {
                this.position = current;  // a second proceed() from the same level re-runs the inner interceptors
            }
        }
        try {
            return this.method.invoke(this.target, this.args);
        } catch (InvocationTargetException ex) {
            throw ex.getTargetException();
        }
    }

    @Override
    public Object getTarget() {
        return this.target;
    }

    @Override
    public Method getMethod() {
        return this.method;
    }

    @Override
    public @Nullable Object @Nullable [] getArgs() {
        return this.args == null ? null : this.args.clone();
    }

    @Override
    public MethodExecutionContext getMethodContext() {
        return this.methodContext;
    }

    @Override
    public @Nullable QueryExecutionContext getQueryContext() {
        return this.queryContext;
    }
}
