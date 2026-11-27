package net.ttddyy.dsproxy.listener.logging;

import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.StatementType;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import net.ttddyy.dsproxy.listener.logging.ParameterRenderer.Kind;
import net.ttddyy.dsproxy.listener.logging.ParameterRenderer.Parameter;
import net.ttddyy.dsproxy.proxy.ParameterSetOperation;
import org.jspecify.annotations.Nullable;

import java.sql.CallableStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * Immutable, thread-safe formatter that turns a {@link QueryExecutionContext} into a log entry.
 *
 * <p>An entry is a list of fields in order. Use {@link #builder()} or {@link #toBuilder()} to select, reorder and
 * customize fields. {@link Encoding#TEXT} and {@link Encoding#MULTILINE} write {@code Label:value} pairs separated by
 * {@code ", "} (multiline starts a new line before type, query, parameters and out-parameters);
 * {@link Encoding#JSON} writes a single JSON object.
 *
 * <p>In JSON, the output of a renderer registered with {@link Builder#field(Field, FieldRenderer)} or
 * {@link Builder#add(String, FieldRenderer)} is always written as a quoted, escaped JSON string (for example
 * {@code field(TIME, (c, sb) -> sb.append("3ms"))} writes {@code "time":"3ms"}), whereas the built-in time, success, batch
 * and size fields are numbers or booleans.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
public final class QueryLogFormatter implements Function<QueryExecutionContext, String> {

    /**
     * Built-in fields. Each has a label used in text and multiline output and a key used in JSON output.
     */
    public enum Field {
        /** Data source name; label {@code Name}, JSON key {@code name}. An unset name is written as an empty string. */
        DATASOURCE("Name", "name"),
        /** Connection id; label {@code Connection}, JSON key {@code connection}. */
        CONNECTION("Connection", "connection"),
        /** Isolation level name; label {@code Isolation}, JSON key {@code isolation}. */
        ISOLATION("Isolation", "isolation"),
        /** Elapsed time in milliseconds; label {@code Time}, JSON key {@code time}. */
        TIME("Time", "time"),
        /** Whether the execution succeeded; label {@code Success}, JSON key {@code success}. */
        SUCCESS("Success", "success"),
        /** Statement type; label {@code Type}, JSON key {@code type}. */
        TYPE("Type", "type"),
        /** Whether the execution is a batch; label {@code Batch}, JSON key {@code batch}. */
        BATCH("Batch", "batch"),
        /** Number of queries; label {@code QuerySize}, JSON key {@code querySize}. */
        QUERY_SIZE("QuerySize", "querySize"),
        /** Batch size; label {@code BatchSize}, JSON key {@code batchSize}. */
        BATCH_SIZE("BatchSize", "batchSize"),
        /** Query texts, after the SQL formatter; label {@code Query}, JSON key {@code query}. */
        QUERIES("Query", "query"),
        /**
         * Parameters rendered by the {@link ParameterRenderer}; label {@code Params}, JSON key {@code params}.
         */
        PARAMETERS("Params", "params"),
        /**
         * Values of the registered out-parameters, read from the {@link CallableStatement}; label {@code OutParams},
         * JSON key {@code outParams}. Only meaningful after execution: when formatting a slow query (the statement is
         * still running) the values are not read and each set is written empty, {@code ()} or {@code {}} in JSON.
         */
        OUT_PARAMETERS("OutParams", "outParams");

        private final String label;
        private final String jsonKey;

        Field(String label, String jsonKey) {
            this.label = label;
            this.jsonKey = jsonKey;
        }
    }

    /**
     * Layout of a log entry.
     */
    public enum Encoding {
        /** Single line, {@code Label:value} pairs separated by {@code ", "}. */
        TEXT,
        /** Like {@link #TEXT} with a leading line break and a new line before type, query, parameters and out-parameters. */
        MULTILINE,
        /** A single JSON object. */
        JSON
    }

    private static final Set<Field> NEW_LINE_FIELDS = EnumSet.of(Field.TYPE, Field.QUERIES, Field.PARAMETERS,
            Field.OUT_PARAMETERS);

    private record Entry(@Nullable Field field, String label, String jsonKey, @Nullable FieldRenderer override) {
    }

    private final List<Entry> entries;
    private final Encoding encoding;
    private final UnaryOperator<String> sqlFormatter;
    private final ParameterRenderer parameterRenderer;

    private QueryLogFormatter(Builder b) {
        this.entries = List.copyOf(b.entries);
        this.encoding = b.encoding;
        this.sqlFormatter = b.sqlFormatter;
        this.parameterRenderer = b.parameterRenderer;
    }

    /**
     * Text encoding with the 1.x default fields: data source, connection, time, success, type, batch, query size, batch
     * size, queries and parameters.
     */
    public static QueryLogFormatter defaults() {
        return new Builder(List.of(Field.DATASOURCE, Field.CONNECTION, Field.TIME, Field.SUCCESS, Field.TYPE,
                Field.BATCH, Field.QUERY_SIZE, Field.BATCH_SIZE, Field.QUERIES, Field.PARAMETERS)).build();
    }

    /**
     * Text encoding with only time, success, queries and parameters.
     */
    public static QueryLogFormatter compact() {
        return new Builder(List.of(Field.TIME, Field.SUCCESS, Field.QUERIES, Field.PARAMETERS)).build();
    }

    /**
     * The {@link #defaults()} fields in {@link Encoding#MULTILINE}.
     */
    public static QueryLogFormatter multiline() {
        return defaults().toBuilder().encoding(Encoding.MULTILINE).build();
    }

    /**
     * The {@link #defaults()} fields in {@link Encoding#JSON}.
     */
    public static QueryLogFormatter json() {
        return defaults().toBuilder().encoding(Encoding.JSON).build();
    }

    /**
     * @return a builder initialized from {@link #defaults()}
     */
    public static Builder builder() {
        return defaults().toBuilder();
    }

    /**
     * @return a new builder initialized with this formatter's fields, encoding, SQL formatter and parameter renderer;
     * this formatter is not affected by changes to the builder
     */
    public Builder toBuilder() {
        Builder b = new Builder(List.of());
        b.entries.addAll(this.entries);
        b.encoding = this.encoding;
        b.sqlFormatter = this.sqlFormatter;
        b.parameterRenderer = this.parameterRenderer;
        return b;
    }

    @Override
    public String apply(QueryExecutionContext ctx) {
        return format(ctx);
    }

    /**
     * Format the context into a new string.
     */
    public String format(QueryExecutionContext ctx) {
        StringBuilder out = new StringBuilder(256);
        formatTo(ctx, out);
        return out.toString();
    }

    /**
     * Append the formatted context to {@code out}.
     */
    public void formatTo(QueryExecutionContext ctx, StringBuilder out) {
        boolean json = this.encoding == Encoding.JSON;
        boolean multiline = this.encoding == Encoding.MULTILINE;
        if (json) {
            out.append('{');
        } else if (multiline) {
            out.append(System.lineSeparator());
        }
        boolean first = true;
        for (Entry e : this.entries) {
            if (!first) {
                out.append(multiline && e.field != null && NEW_LINE_FIELDS.contains(e.field)
                        ? System.lineSeparator() : ", ");
            }
            first = false;
            if (json) {
                LogFields.appendJsonString(out, e.jsonKey);
                out.append(':');
            } else {
                out.append(e.label).append(':');
            }
            if (e.override != null) {
                if (json) {
                    StringBuilder scratch = new StringBuilder();
                    e.override.render(ctx, scratch);
                    LogFields.appendJsonString(out, scratch.toString());
                } else {
                    e.override.render(ctx, out);
                }
            } else {
                renderBuiltin(Objects.requireNonNull(e.field), ctx, out, json);
            }
        }
        if (json) {
            out.append('}');
        }
    }

    private void renderBuiltin(Field field, QueryExecutionContext ctx, StringBuilder out, boolean json) {
        switch (field) {
            case DATASOURCE -> {
                String name = ctx.getDataSourceName();
                writeString(out, name == null ? "" : name, json);
            }
            case CONNECTION -> writeString(out, ctx.getConnectionId(), json);
            case ISOLATION -> writeString(out, LogFields.isolationName(ctx.getIsolationLevel()), json);
            case TIME -> out.append(ctx.getElapsedTime().toMillis());
            case SUCCESS -> out.append(json ? String.valueOf(ctx.isSuccess()) : ctx.isSuccess() ? "True" : "False");
            case TYPE -> writeString(out, typeName(ctx.getStatementType()), json);
            case BATCH -> out.append(json ? String.valueOf(ctx.isBatch()) : ctx.isBatch() ? "True" : "False");
            case QUERY_SIZE -> out.append(ctx.getQueries().size());
            case BATCH_SIZE -> out.append(ctx.getBatchSize());
            case QUERIES -> writeQueries(ctx, out, json);
            case PARAMETERS -> writeParameters(ctx, out, json, false);
            case OUT_PARAMETERS -> writeParameters(ctx, out, json, true);
        }
    }

    /** Plain text is written as is; JSON is quoted and escaped. */
    private static void writeString(StringBuilder out, @Nullable String value, boolean json) {
        if (json) {
            LogFields.appendJsonString(out, value);
        } else {
            out.append(value);
        }
    }

    private static String typeName(@Nullable StatementType type) {
        if (type == null) {
            return "Unknown";
        }
        return switch (type) {
            case STATEMENT -> "Statement";
            case PREPARED -> "Prepared";
            case CALLABLE -> "Callable";
        };
    }

    private void writeQueries(QueryExecutionContext ctx, StringBuilder out, boolean json) {
        out.append('[');
        boolean first = true;
        for (QueryInfo q : ctx.getQueries()) {
            if (!first) {
                out.append(',');
            }
            first = false;
            String sql = q.getQuery();
            String text = sql == null ? null : this.sqlFormatter.apply(sql);
            if (json) {
                LogFields.appendJsonString(out, text);
            } else {
                out.append('"').append(text == null ? "null" : text).append('"');
            }
        }
        out.append(']');
    }

    /**
     * Write the parameters, or only the {@code REGISTER_OUT} ones with the values read from the statement.
     */
    private void writeParameters(QueryExecutionContext ctx, StringBuilder out, boolean json, boolean outOnly) {
        boolean prepared = ctx.getStatementType() == StatementType.PREPARED;
        boolean keyed = outOnly || !prepared;  // PREPARED parameters are written by position only
        // a slow-query context is built while the statement is still running; reading out values could block
        CallableStatement callable = !(ctx instanceof ElapsedTimeContext) && ctx.getStatement() instanceof CallableStatement cs
                ? cs : null;
        out.append('[');
        boolean firstSet = true;
        for (QueryInfo q : ctx.getQueries()) {
            for (List<ParameterSetOperation> set : q.getParametersList()) {
                if (!firstSet) {
                    out.append(',');
                }
                firstSet = false;
                out.append(!json ? '(' : keyed ? '{' : '[');
                boolean first = true;
                for (Parameter p : LogFields.collect(set)) {
                    String value;
                    if (outOnly) {
                        if (p.kind() != Kind.REGISTER_OUT || callable == null) {
                            continue;
                        }
                        value = outValue(callable, p);
                    } else {
                        value = this.parameterRenderer.render(p);
                    }
                    if (!first) {
                        out.append(',');
                    }
                    first = false;
                    if (keyed) {
                        String key = p.name() != null ? p.name() : String.valueOf(p.index());
                        if (json) {
                            LogFields.appendJsonString(out, key);
                            out.append(':');
                        } else {
                            out.append(key).append('=');
                        }
                    }
                    writeString(out, value, json);
                }
                out.append(!json ? ')' : keyed ? '}' : ']');
            }
        }
        out.append(']');
    }

    private static @Nullable String outValue(CallableStatement cs, Parameter p) {
        try {
            Object v = p.name() != null ? cs.getObject(p.name()) : cs.getObject(p.index());
            return v == null ? null : String.valueOf(v);
        } catch (SQLException e) {
            return "[FAILED TO RETRIEVE]";
        }
    }

    /**
     * Mutable builder; not thread-safe. Arguments must not be {@code null}.
     */
    public static final class Builder {

        private final List<Entry> entries = new ArrayList<>();
        private Encoding encoding = Encoding.TEXT;
        private UnaryOperator<String> sqlFormatter = UnaryOperator.identity();
        private ParameterRenderer parameterRenderer = ParameterRenderer.defaults();

        private Builder(List<Field> fields) {
            for (Field f : fields) {
                this.entries.add(entryOf(f));
            }
        }

        private static Entry entryOf(Field f) {
            return new Entry(f, f.label, f.jsonKey, null);
        }

        /**
         * Select and order the built-in fields. Field renderers set earlier with {@link #field} are kept; fields added
         * with {@link #add} are dropped.
         *
         * @throws IllegalArgumentException if no field is given or a field is repeated
         */
        public Builder fields(Field... fields) {
            if (Objects.requireNonNull(fields, "fields").length == 0) {
                throw new IllegalArgumentException("fields must not be empty");
            }
            List<Entry> picked = new ArrayList<>();
            for (Field f : fields) {
                Objects.requireNonNull(f, "field");
                for (Entry e : picked) {
                    if (e.field == f) {
                        throw new IllegalArgumentException("duplicate field: " + f);
                    }
                }
                Entry existing = find(f);
                picked.add(existing != null ? existing : entryOf(f));
            }
            this.entries.clear();
            this.entries.addAll(picked);
            return this;
        }

        /**
         * Remove the given built-in fields. Fields that are not selected are ignored.
         */
        public Builder without(Field... fields) {
            for (Field f : Objects.requireNonNull(fields, "fields")) {
                Objects.requireNonNull(f, "field");
                this.entries.removeIf(e -> e.field == f);
            }
            return this;
        }

        /**
         * Replace the value writer of a field; the label and JSON key are kept. The field is appended if not selected.
         * In JSON the renderer output is written as a quoted, escaped string.
         */
        public Builder field(Field field, FieldRenderer renderer) {
            Objects.requireNonNull(field, "field");
            Entry e = new Entry(field, field.label, field.jsonKey, Objects.requireNonNull(renderer, "renderer"));
            int i = this.entries.indexOf(find(field));
            if (i >= 0) {
                this.entries.set(i, e);
            } else {
                this.entries.add(e);
            }
            return this;
        }

        /**
         * Append a custom field; {@code name} is its label and JSON key. In JSON the renderer output is written as a
         * quoted, escaped string.
         *
         * @throws IllegalArgumentException if the name equals the label or JSON key of a built-in field, or the name
         *                                  of a custom field already added
         */
        public Builder add(String name, FieldRenderer renderer) {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(renderer, "renderer");
            for (Field f : Field.values()) {
                if (f.label.equals(name) || f.jsonKey.equals(name)) {
                    throw new IllegalArgumentException("name clashes with built-in field: " + name);
                }
            }
            for (Entry e : this.entries) {
                if (e.label.equals(name)) {
                    throw new IllegalArgumentException("duplicate field name: " + name);
                }
            }
            this.entries.add(new Entry(null, name, name, renderer));
            return this;
        }

        /**
         * Function applied to each query text before it is written. Default: identity.
         */
        public Builder sqlFormatter(UnaryOperator<String> sqlFormatter) {
            this.sqlFormatter = Objects.requireNonNull(sqlFormatter, "sqlFormatter");
            return this;
        }

        /**
         * Renderer for the {@link Field#PARAMETERS} values. Default: {@link ParameterRenderer#defaults()}.
         */
        public Builder parameterRenderer(ParameterRenderer parameterRenderer) {
            this.parameterRenderer = Objects.requireNonNull(parameterRenderer, "parameterRenderer");
            return this;
        }

        /**
         * Default: {@link Encoding#TEXT}.
         */
        public Builder encoding(Encoding encoding) {
            this.encoding = Objects.requireNonNull(encoding, "encoding");
            return this;
        }

        /**
         * @return an immutable formatter
         */
        public QueryLogFormatter build() {
            return new QueryLogFormatter(this);
        }

        private @Nullable Entry find(Field f) {
            for (Entry e : this.entries) {
                if (e.field == f) {
                    return e;
                }
            }
            return null;
        }
    }
}
