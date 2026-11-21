package net.ttddyy.dsproxy.listener.logging;

import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.StatementType;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import net.ttddyy.dsproxy.listener.logging.ParameterRenderer.Parameter;
import net.ttddyy.dsproxy.proxy.ParameterSetOperation;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * Immutable, thread-safe formatter that turns a {@link QueryExecutionContext} into a log entry.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0
 */
public final class QueryLogFormatter implements Function<QueryExecutionContext, String> {

    public enum Field {
        DATASOURCE("Name", "name"),
        CONNECTION("Connection", "connection"),
        ISOLATION("Isolation", "isolation"),
        TIME("Time", "time"),
        SUCCESS("Success", "success"),
        TYPE("Type", "type"),
        BATCH("Batch", "batch"),
        QUERY_SIZE("QuerySize", "querySize"),
        BATCH_SIZE("BatchSize", "batchSize"),
        QUERIES("Query", "query"),
        PARAMETERS("Params", "params"),
        OUT_PARAMETERS("OutParams", "outParams");

        private final String label;
        private final String jsonKey;

        Field(String label, String jsonKey) {
            this.label = label;
            this.jsonKey = jsonKey;
        }
    }

    /**
     * Task 2 implements {@code MULTILINE} and {@code JSON}.
     */
    public enum Encoding {
        TEXT, MULTILINE, JSON
    }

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

    public static QueryLogFormatter defaults() {
        return new Builder(List.of(Field.DATASOURCE, Field.CONNECTION, Field.TIME, Field.SUCCESS, Field.TYPE,
                Field.BATCH, Field.QUERY_SIZE, Field.BATCH_SIZE, Field.QUERIES, Field.PARAMETERS)).build();
    }

    public static QueryLogFormatter compact() {
        return new Builder(List.of(Field.TIME, Field.SUCCESS, Field.QUERIES, Field.PARAMETERS)).build();
    }

    public static Builder builder() {
        return defaults().toBuilder();
    }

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

    public String format(QueryExecutionContext ctx) {
        StringBuilder out = new StringBuilder(256);
        formatTo(ctx, out);
        return out.toString();
    }

    public void formatTo(QueryExecutionContext ctx, StringBuilder out) {
        boolean first = true;
        for (Entry e : this.entries) {
            if (!first) {
                out.append(", ");
            }
            first = false;
            out.append(e.label).append(':');
            if (e.override != null) {
                e.override.render(ctx, out);
            } else {
                renderBuiltin(java.util.Objects.requireNonNull(e.field), ctx, out);
            }
        }
    }

    private void renderBuiltin(Field field, QueryExecutionContext ctx, StringBuilder out) {
        switch (field) {
            case DATASOURCE -> {
                String name = ctx.getDataSourceName();
                out.append(name == null ? "" : name);
            }
            case CONNECTION -> out.append(ctx.getConnectionId());
            case ISOLATION -> out.append(LogFields.isolationName(ctx.getIsolationLevel()));
            case TIME -> out.append(ctx.getElapsedTime().toMillis());
            case SUCCESS -> out.append(ctx.isSuccess() ? "True" : "False");
            case TYPE -> out.append(typeName(ctx.getStatementType()));
            case BATCH -> out.append(ctx.isBatch() ? "True" : "False");
            case QUERY_SIZE -> out.append(ctx.getQueries().size());
            case BATCH_SIZE -> out.append(ctx.getBatchSize());
            case QUERIES -> writeQueries(ctx, out);
            case PARAMETERS -> writeParameters(ctx, out);
            case OUT_PARAMETERS -> throw new UnsupportedOperationException(String.valueOf(field));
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

    private void writeQueries(QueryExecutionContext ctx, StringBuilder out) {
        out.append('[');
        boolean first = true;
        for (QueryInfo q : ctx.getQueries()) {
            if (!first) {
                out.append(',');
            }
            first = false;
            String sql = q.getQuery();
            out.append('"').append(sql == null ? "null" : this.sqlFormatter.apply(sql)).append('"');
        }
        out.append(']');
    }

    private void writeParameters(QueryExecutionContext ctx, StringBuilder out) {
        boolean prepared = ctx.getStatementType() == StatementType.PREPARED;
        out.append('[');
        boolean firstSet = true;
        for (QueryInfo q : ctx.getQueries()) {
            for (List<ParameterSetOperation> set : q.getParametersList()) {
                if (!firstSet) {
                    out.append(',');
                }
                firstSet = false;
                out.append('(');
                boolean first = true;
                for (Parameter p : LogFields.collect(set)) {
                    if (!first) {
                        out.append(',');
                    }
                    first = false;
                    if (!prepared) {
                        out.append(p.name() != null ? p.name() : String.valueOf(p.index())).append('=');
                    }
                    out.append(this.parameterRenderer.render(p));
                }
                out.append(')');
            }
        }
        out.append(']');
    }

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
         * Select and order the built-in fields. Field renderers set earlier are kept; fields added with
         * {@link #add} are dropped.
         */
        public Builder fields(Field... fields) {
            if (fields.length == 0) {
                throw new IllegalArgumentException("fields must not be empty");
            }
            List<Entry> picked = new ArrayList<>();
            for (Field f : fields) {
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

        public Builder without(Field... fields) {
            for (Field f : fields) {
                this.entries.removeIf(e -> e.field == f);
            }
            return this;
        }

        /**
         * Replace the value writer of a field; the label is kept. The field is appended if not selected.
         */
        public Builder field(Field field, FieldRenderer renderer) {
            Entry e = new Entry(field, field.label, field.jsonKey, renderer);
            int i = this.entries.indexOf(find(field));
            if (i >= 0) {
                this.entries.set(i, e);
            } else {
                this.entries.add(e);
            }
            return this;
        }

        /**
         * Append a custom field; {@code name} is its label.
         */
        public Builder add(String name, FieldRenderer renderer) {
            for (Field f : Field.values()) {
                if (f.label.equals(name)) {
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

        public Builder sqlFormatter(UnaryOperator<String> sqlFormatter) {
            this.sqlFormatter = sqlFormatter;
            return this;
        }

        public Builder parameterRenderer(ParameterRenderer parameterRenderer) {
            this.parameterRenderer = parameterRenderer;
            return this;
        }

        public Builder encoding(Encoding encoding) {
            this.encoding = encoding;
            return this;
        }

        public QueryLogFormatter build() {
            if (this.encoding != Encoding.TEXT || find(Field.OUT_PARAMETERS) != null) {
                throw new UnsupportedOperationException("MULTILINE, JSON and OUT_PARAMETERS are not supported yet");
            }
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
