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
 * @author Tadaya Tsuyukubo
 * @since 2.0
 */
@FunctionalInterface
public interface ParameterRenderer {

    /**
     * @return text to log; {@code null} is logged as {@code null}
     */
    @Nullable String render(Parameter p);

    /**
     * @param index   1-based index, {@code 0} when set by name
     * @param sqlType for {@code SET_NULL} an {@code Integer}; for {@code REGISTER_OUT} an {@code Integer} or
     *                {@link SQLType}; otherwise {@code null}
     */
    record Parameter(int index, @Nullable String name, @Nullable Object value, Kind kind, @Nullable Object sqlType) {
    }

    enum Kind {
        SET, SET_NULL, REGISTER_OUT
    }

    static ParameterRenderer defaults() {
        return ParameterRenderer::renderDefault;
    }

    /**
     * Render {@code ***} for sensitive parameters and the default rendering for the rest.
     */
    static ParameterRenderer masking(Predicate<Parameter> sensitive) {
        return p -> sensitive.test(p) ? "***" : renderDefault(p);
    }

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

    private static String renderValue(@Nullable Object v) {
        if (v == null) {
            return "null";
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
