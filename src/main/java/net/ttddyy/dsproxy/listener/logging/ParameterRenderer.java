package net.ttddyy.dsproxy.listener.logging;

import org.jspecify.annotations.Nullable;

import java.io.InputStream;
import java.io.Reader;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.JDBCType;
import java.sql.SQLType;
import java.util.Arrays;
import java.util.function.Predicate;

/**
 * Converts a parameter to the text written in the log.
 *
 * <p>Returning {@code null} writes {@code null} in text output and JSON {@code null} in JSON output.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
@FunctionalInterface
public interface ParameterRenderer {

    /**
     * @return text to log; {@code null} is logged as {@code null}
     */
    @Nullable String render(Parameter p);

    /**
     * A parameter set on, or registered for, a statement.
     *
     * @param index   1-based index, {@code 0} when set by name
     * @param name    parameter name, or {@code null} when set by index
     * @param value   the value for {@link Kind#SET}; {@code null} otherwise or when a {@code null} was set
     * @param kind    what the operation did
     * @param sqlType for {@code SET_NULL} an {@code Integer}; for {@code REGISTER_OUT} an {@code Integer} or
     *                {@link SQLType}; otherwise {@code null}
     */
    record Parameter(int index, @Nullable String name, @Nullable Object value, Kind kind, @Nullable Object sqlType) {
    }

    /**
     * The kind of parameter operation.
     */
    enum Kind {
        /** A value was set with a {@code setXxx} method. */
        SET,
        /** {@code setNull} was called. */
        SET_NULL,
        /** {@code registerOutParameter} was called. */
        REGISTER_OUT
    }

    /**
     * The default rendering: values via {@code toString()} (arrays with {@code Arrays.toString}, {@code byte[]} as
     * {@code byte[n]}, {@code Blob}/{@code Clob}/{@code InputStream}/{@code Reader} as {@code <blob>}, {@code <clob>},
     * {@code <stream>}, {@code <reader>}), a set {@code null} value as {@code null}, {@code setNull} as
     * {@code NULL(TYPE)} and an out-parameter as {@code OUTPUT(TYPE[code])}.
     */
    static ParameterRenderer defaults() {
        return ParameterRenderer::renderDefault;
    }

    /**
     * Render {@code ***} for sensitive parameters and the default rendering for the rest.
     */
    static ParameterRenderer masking(Predicate<Parameter> sensitive) {
        return p -> sensitive.test(p) ? "***" : renderDefault(p);
    }

    /**
     * Render every parameter as {@code ?}.
     */
    static ParameterRenderer hidden() {
        return p -> "?";
    }

    private static @Nullable String renderDefault(Parameter p) {
        return switch (p.kind()) {
            case SET_NULL -> {
                String name = typeName(p.sqlType());
                yield name == null ? "NULL" : "NULL(" + name + ")";
            }
            case REGISTER_OUT -> {
                Object type = p.sqlType();
                if (type instanceof Integer code) {
                    String name = typeName(code);
                    yield name == null ? "OUTPUT(" + code + ")" : "OUTPUT(" + name + "[" + code + "])";
                }
                yield "OUTPUT(" + type + ")";
            }
            case SET -> renderValue(p.value());
        };
    }

    private static @Nullable String typeName(@Nullable Object sqlType) {
        if (sqlType instanceof Integer code) {
            try {
                return JDBCType.valueOf(code).getName();
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        return null;
    }

    private static @Nullable String renderValue(@Nullable Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof byte[] a) {
            return "byte[" + a.length + "]";
        }
        if (v instanceof Object[] a) {
            return Arrays.deepToString(a);
        }
        if (v instanceof int[] a) {
            return Arrays.toString(a);
        }
        if (v instanceof long[] a) {
            return Arrays.toString(a);
        }
        if (v instanceof short[] a) {
            return Arrays.toString(a);
        }
        if (v instanceof char[] a) {
            return Arrays.toString(a);
        }
        if (v instanceof boolean[] a) {
            return Arrays.toString(a);
        }
        if (v instanceof float[] a) {
            return Arrays.toString(a);
        }
        if (v instanceof double[] a) {
            return Arrays.toString(a);
        }
        if (v instanceof Blob) {
            return "<blob>";
        }
        if (v instanceof Clob) {
            return "<clob>";
        }
        if (v instanceof InputStream) {
            return "<stream>";
        }
        if (v instanceof Reader) {
            return "<reader>";
        }
        return v.toString();
    }
}
