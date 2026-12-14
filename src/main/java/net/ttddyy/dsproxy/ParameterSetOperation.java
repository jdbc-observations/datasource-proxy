package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.internal.StatementMethodNames;
import net.ttddyy.dsproxy.internal.StatementProxyHandler;

import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;

/**
 * Keeps a method and its arguments when a parameter-setting method is called.
 *
 * @author Tadaya Tsuyukubo
 * @see StatementProxyHandler
 * @since 1.2
 */
public class ParameterSetOperation {

    /**
     * Checks whether the given operation is a {@link java.sql.CallableStatement#registerOutParameter} call.
     *
     * @param operation a parameter set operation
     * @return {@code true} if this is a {@code registerOutParameter} operation
     * @since 1.4
     */
    public static boolean isRegisterOutParameterOperation(ParameterSetOperation operation) {
        String methodName = operation.getMethod().getName();
        return StatementMethodNames.PARAMETER_METHOD_REGISTER_OUT_PARAMETER.equals(methodName);
    }

    /**
     * Checks whether the given operation is a {@code setNull} call.
     *
     * @param operation a parameter set operation
     * @return {@code true} if this is a {@code setNull} operation
     * @since 1.4
     */
    public static boolean isSetNullParameterOperation(ParameterSetOperation operation) {
        String methodName = operation.getMethod().getName();
        return StatementMethodNames.PARAMETER_METHOD_SET_NULL.equals(methodName);
    }

    private Method method;
    private @Nullable Object[] args;

    @SuppressWarnings("NullAway.Init")  // bean-style construction; callers set method and args
    public ParameterSetOperation() {
    }

    public ParameterSetOperation(Method method, @Nullable Object[] args) {
        this.method = method;
        this.args = args;
    }


    public Method getMethod() {
        return method;
    }

    public void setMethod(Method method) {
        this.method = method;
    }

    public @Nullable Object[] getArgs() {
        return args;
    }

    public void setArgs(@Nullable Object[] args) {
        this.args = args;
    }
}
