package net.ttddyy.dsproxy.listener.logging;

import net.ttddyy.dsproxy.QueryExecutionContextBuilder;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.QueryInfoBuilder;
import net.ttddyy.dsproxy.StatementType;
import net.ttddyy.dsproxy.listener.logging.QueryLogFormatter.Encoding;
import net.ttddyy.dsproxy.listener.logging.QueryLogFormatter.Field;
import net.ttddyy.dsproxy.proxy.MutableQueryExecutionContext;
import net.ttddyy.dsproxy.proxy.ParameterSetOperation;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.lang.reflect.Method;
import java.sql.Blob;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.JDBCType;
import java.sql.NClob;
import java.sql.PreparedStatement;
import java.sql.SQLType;
import java.sql.Types;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static net.ttddyy.dsproxy.listener.logging.QueryLogFormatter.Field.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class QueryLogFormatterTest {

    private final MutableQueryExecutionContext ctx = LogFixtures.prepared();

    @Test
    void defaultsMatch1xLayout() {
        assertThat(QueryLogFormatter.defaults().format(ctx)).isEqualTo(
                "Name:ds, Connection:1, Time:3, Success:True, Type:Prepared, Batch:False, QuerySize:1, BatchSize:0, "
                        + "Query:[\"SELECT * FROM emp WHERE id = ? AND name = ?\"], Params:[(42,foo)]");
    }

    @Test
    void statementAndCallableParams() {
        MutableQueryExecutionContext statement = QueryExecutionContextBuilder.create()
                .statementType(StatementType.STATEMENT).build();
        QueryExecutionContextBuilder.withQueries(statement, List.of(QueryInfoBuilder.create().query("select 1").build()));
        assertThat(QueryLogFormatter.defaults().format(statement))
                .endsWith("Type:Statement, Batch:False, QuerySize:1, BatchSize:0, Query:[\"select 1\"], Params:[()]");

        MutableQueryExecutionContext callable = QueryExecutionContextBuilder.create()
                .statementType(StatementType.CALLABLE).build();
        QueryExecutionContextBuilder.withQueries(callable, List.of(
                QueryInfoBuilder.create().query("call p(?,?)").param("id", 1).param("name", "x").build()));
        assertThat(QueryLogFormatter.defaults().format(callable)).endsWith("Params:[(id=1,name=x)]");
    }

    @Test
    void batchParams() {
        MutableQueryExecutionContext batch = QueryExecutionContextBuilder.create()
                .statementType(StatementType.PREPARED).batch(true).batchSize(2).build();
        QueryExecutionContextBuilder.withQueries(batch, List.of(QueryInfoBuilder.create().query("insert")
                .batchParam(0, 1, "a").batchParam(1, 1, "b").build()));
        assertThat(QueryLogFormatter.defaults().format(batch)).contains("Batch:True").endsWith("Params:[(a),(b)]");
    }

    @Test
    void parametersSortedLastWins() throws Exception {
        Method setString = PreparedStatement.class.getMethod("setString", int.class, String.class);
        assertThat(QueryLogFormatter.defaults().format(withOps(StatementType.PREPARED,
                op(setString, 2, "b"), op(setString, 1, "a"), op(setString, 2, "c"), op(setString, 10, "z"))))
                .endsWith("Params:[(a,c,z)]");
    }

    @Test
    void textNullValues() throws Exception {
        Method setString = PreparedStatement.class.getMethod("setString", int.class, String.class);
        MutableQueryExecutionContext c = withOps(StatementType.PREPARED, op(setString, 1, null));
        c.getQueries().get(0).setQuery(null);
        String out = QueryLogFormatter.defaults().format(c);
        assertThat(out).startsWith("Name:, Connection:null, ").contains("Query:[\"null\"]").contains("Params:[(null)]");
    }

    @Test
    void isolationField() {
        MutableQueryExecutionContext c = LogFixtures.prepared();
        c.setIsolationLevel(Connection.TRANSACTION_READ_COMMITTED);
        assertThat(QueryLogFormatter.builder().fields(ISOLATION).build().format(c)).isEqualTo("Isolation:READ_COMMITTED");
    }

    @Test
    void defaultParameterRendering() throws Exception {
        Method set = PreparedStatement.class.getMethod("setObject", int.class, Object.class);
        Method setNull = PreparedStatement.class.getMethod("setNull", int.class, int.class);
        Method out = CallableStatement.class.getMethod("registerOutParameter", int.class, int.class);
        Method outType = CallableStatement.class.getMethod("registerOutParameter", int.class, SQLType.class);

        assertThat(render(op(set, 1, new int[]{1, 2}))).isEqualTo("[1, 2]");
        assertThat(render(op(set, 1, new String[][]{{"a"}}))).isEqualTo("[[a]]");
        assertThat(render(op(set, 1, new byte[16]))).isEqualTo("byte[16]");
        assertThat(render(op(set, 1, mock(Blob.class)))).isEqualTo("<blob>");
        assertThat(render(op(set, 1, mock(Clob.class)))).isEqualTo("<clob>");
        assertThat(render(op(set, 1, mock(NClob.class)))).isEqualTo("<clob>");
        assertThat(render(op(set, 1, new ByteArrayInputStream(new byte[0])))).isEqualTo("<stream>");
        assertThat(render(op(set, 1, new StringReader("")))).isEqualTo("<reader>");
        assertThat(render(op(setNull, 1, Types.VARCHAR))).isEqualTo("NULL(VARCHAR)");
        assertThat(render(op(setNull, 1, 99999))).isEqualTo("NULL");
        assertThat(render(op(out, 1, Types.INTEGER))).isEqualTo("OUTPUT(INTEGER[4])");
        assertThat(render(op(out, 1, 99999))).isEqualTo("OUTPUT(99999)");
        assertThat(render(op(outType, 1, JDBCType.DATE))).isEqualTo("OUTPUT(DATE)");
    }

    @Test
    void withoutDropsFields() {
        assertThat(QueryLogFormatter.builder().without(DATASOURCE, CONNECTION, BATCH_SIZE).build().format(ctx))
                .startsWith("Time:3, Success:True, Type:Prepared, Batch:False, QuerySize:1, Query:");
    }

    @Test
    void fieldsPicksAndOrders() {
        assertThat(QueryLogFormatter.builder().fields(QUERIES, PARAMETERS, TIME).build().format(ctx))
                .isEqualTo("Query:[\"SELECT * FROM emp WHERE id = ? AND name = ?\"], Params:[(42,foo)], Time:3");
    }

    @Test
    void fieldReplacesValueKeepsLabel() {
        assertThat(QueryLogFormatter.builder()
                .field(TIME, (c, sb) -> sb.append(c.getElapsedTime().toMillis() / 1000.0).append('s')).build().format(ctx))
                .contains("Time:0.003s, ");
    }

    @Test
    void addAppendsCustomField() {
        assertThat(QueryLogFormatter.builder().add("Tenant", (c, sb) -> sb.append("t1")).build().format(ctx))
                .endsWith(", Tenant:t1");
    }

    @Test
    void sqlFormatterAppliesToEachQuery() {
        assertThat(QueryLogFormatter.builder().sqlFormatter(String::toLowerCase).build().format(ctx))
                .contains("Query:[\"select * from emp where id = ? and name = ?\"]");
    }

    @Test
    void maskingParameter() {
        assertThat(QueryLogFormatter.builder().parameterRenderer(ParameterRenderer.masking(p -> p.index() == 2))
                .build().format(ctx)).endsWith("Params:[(42,***)]");
        assertThat(QueryLogFormatter.builder().parameterRenderer(ParameterRenderer.hidden()).build().format(ctx))
                .endsWith("Params:[(?,?)]");
    }

    @Test
    void compactPreset() {
        assertThat(QueryLogFormatter.compact().format(ctx)).isEqualTo(
                "Time:3, Success:True, Query:[\"SELECT * FROM emp WHERE id = ? AND name = ?\"], Params:[(42,foo)]");
    }

    @Test
    void toBuilderLeavesSourceUnchanged() {
        QueryLogFormatter base = QueryLogFormatter.defaults();
        base.toBuilder().without(Field.PARAMETERS).sqlFormatter(s -> "X").build();
        assertThat(base.format(ctx)).isEqualTo(QueryLogFormatter.defaults().format(ctx));
    }

    @Test
    void builderRejectsBadInput() {
        QueryLogFormatter.Builder b = QueryLogFormatter.builder();
        assertThatThrownBy(b::fields).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> b.fields(TIME, TIME)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> b.add("Time", (c, sb) -> {})).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> b.add("name", (c, sb) -> {})).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> b.add("time", (c, sb) -> {})).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> b.add("querySize", (c, sb) -> {})).isInstanceOf(IllegalArgumentException.class);
        b.add("Tenant", (c, sb) -> {});
        assertThatThrownBy(() -> b.add("Tenant", (c, sb) -> {})).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void builderRejectsNulls() {
        QueryLogFormatter.Builder b = QueryLogFormatter.builder();
        assertThatThrownBy(() -> b.sqlFormatter(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> b.parameterRenderer(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> b.encoding(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> b.field(TIME, null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> b.field(null, (c, sb) -> {})).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> b.add(null, (c, sb) -> {})).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> b.add("x", null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> b.fields((Field[]) null)).isInstanceOf(NullPointerException.class).hasMessage("fields");
        assertThatThrownBy(() -> b.fields(TIME, null)).isInstanceOf(NullPointerException.class).hasMessage("field");
        assertThatThrownBy(() -> b.without((Field[]) null)).isInstanceOf(NullPointerException.class).hasMessage("fields");
        assertThatThrownBy(() -> b.without(TIME, null)).isInstanceOf(NullPointerException.class).hasMessage("field");
    }

    private static ParameterSetOperation op(Method method, Object... args) {
        return new ParameterSetOperation(method, args);
    }

    private static MutableQueryExecutionContext withOps(StatementType type, ParameterSetOperation... ops) {
        QueryInfo info = new QueryInfo("select");
        info.setParametersList(new ArrayList<>(List.of(new ArrayList<>(List.of(ops)))));
        MutableQueryExecutionContext c = QueryExecutionContextBuilder.create().statementType(type)
                .elapsedTime(Duration.ZERO).build();
        return QueryExecutionContextBuilder.withQueries(c, List.of(info));
    }

    private static String render(ParameterSetOperation op) {
        String s = QueryLogFormatter.builder().fields(PARAMETERS).build()
                .format(withOps(StatementType.PREPARED, op));
        return s.substring("Params:[(".length(), s.length() - 2);
    }
}
