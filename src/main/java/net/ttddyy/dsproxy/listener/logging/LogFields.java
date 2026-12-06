package net.ttddyy.dsproxy.listener.logging;

import net.ttddyy.dsproxy.listener.logging.ParameterRenderer.Kind;
import net.ttddyy.dsproxy.listener.logging.ParameterRenderer.Parameter;
import net.ttddyy.dsproxy.proxy.ParameterSetOperation;
import org.jspecify.annotations.Nullable;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Helpers shared by the log field writers.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
final class LogFields {

    private static final Comparator<Parameter> ORDER = Comparator.comparingInt(Parameter::index)
            .thenComparing(p -> p.name() == null ? "" : p.name());

    private LogFields() {
    }

    /**
     * Collect one parameter set: the last operation per index/name wins; sorted by index, then name.
     */
    static List<Parameter> collect(List<ParameterSetOperation> operations) {
        Map<Object, Parameter> byKey = new HashMap<>();
        for (ParameterSetOperation op : operations) {
            @Nullable Object[] args = op.getArgs();
            Object key = args[0];  // Integer index or String name; a numeric String is an index
            int index = 0;
            String name = null;
            if (key instanceof Number n) {
                index = n.intValue();
            } else {
                name = String.valueOf(key);
                try {
                    index = Integer.parseInt(name);
                    name = null;
                } catch (NumberFormatException e) {
                    // named parameter
                }
            }
            Parameter p;
            if (ParameterSetOperation.isSetNullParameterOperation(op)) {
                p = new Parameter(index, name, null, Kind.SET_NULL, args[1]);
            } else if (ParameterSetOperation.isRegisterOutParameterOperation(op)) {
                p = new Parameter(index, name, null, Kind.REGISTER_OUT, args[1]);
            } else {
                p = new Parameter(index, name, args[1], Kind.SET, null);
            }
            byKey.put(index != 0 ? (Object) index : name, p);
        }
        List<Parameter> result = new ArrayList<>(byKey.values());
        result.sort(ORDER);
        return result;
    }

    static String isolationName(int level) {
        return switch (level) {
            case Connection.TRANSACTION_NONE -> "NONE";
            case Connection.TRANSACTION_READ_UNCOMMITTED -> "READ_UNCOMMITTED";
            case Connection.TRANSACTION_READ_COMMITTED -> "READ_COMMITTED";
            case Connection.TRANSACTION_REPEATABLE_READ -> "REPEATABLE_READ";
            case Connection.TRANSACTION_SERIALIZABLE -> "SERIALIZABLE";
            default -> "";
        };
    }

    /**
     * Append a quoted, escaped JSON string; {@code null} is appended as JSON {@code null}.
     */
    static void appendJsonString(StringBuilder out, @Nullable String s) {
        if (s == null) {
            out.append("null");
            return;
        }
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append("\\u00").append(Character.forDigit(c >> 4, 16)).append(Character.forDigit(c & 15, 16));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }
}
