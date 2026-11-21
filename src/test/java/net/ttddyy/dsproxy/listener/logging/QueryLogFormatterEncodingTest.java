package net.ttddyy.dsproxy.listener.logging;

import net.ttddyy.dsproxy.QueryExecutionContextBuilder;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.StatementType;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import net.ttddyy.dsproxy.proxy.MutableQueryExecutionContext;
import net.ttddyy.dsproxy.proxy.ParameterSetOperation;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static net.ttddyy.dsproxy.listener.logging.QueryLogFormatter.Field.*;
import static net.ttddyy.dsproxy.listener.logging.ParameterRenderer.masking;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QueryLogFormatterEncodingTest {

    private static final String NL = System.lineSeparator();

    @Test
    void multilineGroupsLikeV1() {
        assertThat(QueryLogFormatter.multiline().format(LogFixtures.prepared())).isEqualTo(NL
                + "Name:ds, Connection:1, Time:3, Success:True" + NL
                + "Type:Prepared, Batch:False, QuerySize:1, BatchSize:0" + NL
                + "Query:[\"SELECT * FROM emp WHERE id = ? AND name = ?\"]" + NL
                + "Params:[(42,foo)]");
    }

    @Test
    void jsonDefaults() {
        assertThat(QueryLogFormatter.json().format(LogFixtures.prepared())).isEqualTo(
                "{\"name\":\"ds\", \"connection\":\"1\", \"time\":3, \"success\":true, \"type\":\"Prepared\", \"batch\":false, "
                        + "\"querySize\":1, \"batchSize\":0, \"query\":[\"SELECT * FROM emp WHERE id = ? AND name = ?\"], "
                        + "\"params\":[[\"42\",\"foo\"]]}");
    }

    @Test
    void jsonCallableParamsAreObjects() throws Exception {
        MutableQueryExecutionContext ctx = ctx(StatementType.CALLABLE, "call p(?)", op(setObject(), "id", 1));
        assertThat(QueryLogFormatter.json().format(ctx)).contains("\"params\":[{\"id\":\"1\"}]");
    }

    @Test
    void jsonEscaping() throws Exception {
        MutableQueryExecutionContext ctx = ctx(StatementType.PREPARED, "select '\"a\\b\n" + (char) 1 + "/'",
                op(setObject(), 1, "a\tb"));
        assertThat(QueryLogFormatter.json().format(ctx))
                .contains("\"query\":[\"select '\\\"a\\\\b\\n\\u0001/'\"]")
                .contains("\"params\":[[\"a\\tb\"]]");
    }

    @Test
    void jsonNullValues() throws Exception {
        MutableQueryExecutionContext ctx = ctx(StatementType.PREPARED, null, op(setObject(), 1, null));
        ctx.setDataSourceName(null);
        ctx.setConnectionId(null);
        assertThat(QueryLogFormatter.json().toBuilder().parameterRenderer(p -> null).build().format(ctx))
                .contains("\"name\":\"\"", "\"connection\":null", "\"query\":[null]", "\"params\":[[null]]");
    }

    @Test
    void jsonNullParameterWithDefaultRenderer() throws Exception {
        MutableQueryExecutionContext ctx = ctx(StatementType.PREPARED, "select ?", op(setObject(), 1, null));
        assertThat(QueryLogFormatter.json().format(ctx)).contains("\"params\":[[null]]");
        assertThat(QueryLogFormatter.defaults().format(ctx)).contains("Params:[(null)]");
    }

    @Test
    void outParametersAreNotReadOnSlowQueryContext() throws Exception {
        CallableStatement cs = mock(CallableStatement.class);
        when(cs.getObject(2)).thenReturn(99);
        MutableQueryExecutionContext ctx = ctx(StatementType.CALLABLE, "call p(?, ?)", op(setObject(), 1, "x"),
                op(CallableStatement.class.getMethod("registerOutParameter", int.class, int.class), 2, Types.INTEGER));
        ctx.setStatement(cs);
        QueryExecutionContext slow = new ElapsedTimeContext(ctx, Duration.ofMillis(5));

        assertThat(QueryLogFormatter.builder().fields(OUT_PARAMETERS).build().format(slow))
                .isEqualTo("OutParams:[()]");
        verify(cs, never()).getObject(anyInt());
    }

    @Test
    void customizationsApplyToJson() {
        String s = QueryLogFormatter.json().toBuilder()
                .parameterRenderer(masking(p -> p.index() == 2)).sqlFormatter(String::toLowerCase)
                .field(TIME, (c, sb) -> sb.append("3ms")).add("tenant", (c, sb) -> sb.append("t\"1")).build()
                .format(LogFixtures.prepared());
        assertThat(s).contains("\"params\":[[\"42\",\"***\"]]", "\"query\":[\"select * from emp", "\"time\":\"3ms\"")
                .endsWith(", \"tenant\":\"t\\\"1\"}");
    }

    @Test
    void outParameters() throws Exception {
        CallableStatement cs = mock(CallableStatement.class);
        when(cs.getObject(2)).thenReturn(99);
        MutableQueryExecutionContext ctx = ctx(StatementType.CALLABLE, "call p(?, ?)", op(setObject(), 1, "x"),
                op(CallableStatement.class.getMethod("registerOutParameter", int.class, int.class), 2, Types.INTEGER));
        ctx.setStatement(cs);

        assertThat(QueryLogFormatter.defaults().toBuilder().fields(DATASOURCE, PARAMETERS, OUT_PARAMETERS).build()
                .format(ctx)).endsWith(", OutParams:[(2=99)]");
        assertThat(QueryLogFormatter.json().toBuilder().fields(DATASOURCE, PARAMETERS, OUT_PARAMETERS).build()
                .format(ctx)).endsWith(", \"outParams\":[{\"2\":\"99\"}]}");

        when(cs.getObject(2)).thenThrow(new SQLException("boom"));
        assertThat(QueryLogFormatter.builder().fields(OUT_PARAMETERS).build().format(ctx))
                .isEqualTo("OutParams:[(2=[FAILED TO RETRIEVE])]");
    }

    @Test
    void outParametersWithoutCallableStatementAreEmpty() {
        MutableQueryExecutionContext ctx = LogFixtures.prepared();
        assertThat(QueryLogFormatter.builder().fields(OUT_PARAMETERS).build().format(ctx))
                .isEqualTo("OutParams:[()]");
        assertThat(QueryLogFormatter.json().toBuilder().fields(OUT_PARAMETERS).build().format(ctx))
                .isEqualTo("{\"outParams\":[{}]}");
    }

    private static Method setObject() throws NoSuchMethodException {
        return PreparedStatement.class.getMethod("setObject", int.class, Object.class);
    }

    private static ParameterSetOperation op(Method method, Object... args) {
        return new ParameterSetOperation(method, args);
    }

    private static MutableQueryExecutionContext ctx(StatementType type, String sql, ParameterSetOperation... ops) {
        QueryInfo info = new QueryInfo(sql);
        info.setParametersList(new ArrayList<>(List.of(new ArrayList<>(List.of(ops)))));
        MutableQueryExecutionContext c = QueryExecutionContextBuilder.create().dataSourceName("ds")
                .connectionId("1").statementType(type).elapsedTime(Duration.ZERO).build();
        return QueryExecutionContextBuilder.withQueries(c, List.of(info));
    }
}
