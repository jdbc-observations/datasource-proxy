package net.ttddyy.dsproxy.listener.logging;

import net.ttddyy.dsproxy.proxy.ParameterSetOperation;
import net.ttddyy.dsproxy.listener.logging.ParameterRenderer.Kind;
import net.ttddyy.dsproxy.listener.logging.ParameterRenderer.Parameter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Helpers shared by the log field writers.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0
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
            Object[] args = op.getArgs();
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
            case java.sql.Connection.TRANSACTION_NONE -> "NONE";
            case java.sql.Connection.TRANSACTION_READ_UNCOMMITTED -> "READ_UNCOMMITTED";
            case java.sql.Connection.TRANSACTION_READ_COMMITTED -> "READ_COMMITTED";
            case java.sql.Connection.TRANSACTION_REPEATABLE_READ -> "REPEATABLE_READ";
            case java.sql.Connection.TRANSACTION_SERIALIZABLE -> "SERIALIZABLE";
            default -> "";
        };
    }
}
