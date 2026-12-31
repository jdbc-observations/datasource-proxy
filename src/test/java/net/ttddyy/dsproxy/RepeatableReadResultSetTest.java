package net.ttddyy.dsproxy;

import net.ttddyy.dsproxy.internal.JdbcProxies;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.io.InputStream;
import java.io.Reader;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Time;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Reads through a {@link ResultSetProxyMode#REPEATABLE_READ} proxy on a real driver: a replay gives what the driver gives.
 */
class RepeatableReadResultSetTest {

    private static final String THREE_ROWS = "select a from (values(1),(2),(3)) as t(a) order by a";

    private interface Read {
        Object apply(ResultSet rs) throws Exception;
    }

    private DataSource hsql;
    private Connection connection;
    private Statement statement;

    @BeforeEach
    void setUp() throws Exception {
        this.hsql = TestUtils.getDataSourceWithData();
        open(ProxyDataSourceBuilder.create(this.hsql).repeatableReadResultSet().build());
    }

    @AfterEach
    void tearDown() throws Exception {
        this.connection.close();
        TestUtils.shutdown(this.hsql);
    }

    private void open(DataSource dataSource) throws SQLException {
        if (this.connection != null) {
            this.connection.close();
        }
        this.connection = dataSource.getConnection();
        this.statement = this.connection.createStatement();
    }

    private ResultSet query(String columns) throws SQLException {
        return this.statement.executeQuery("select " + columns + " from (values(0))");
    }

    /** First pass reads with {@code first} (null: nothing), then the row is replayed. */
    private ResultSet replay(String columns, Read first) throws Exception {
        ResultSet rs = query(columns);
        assertThat(rs.next()).isTrue();
        if (first != null) {
            first.apply(rs);
        }
        assertThat(rs.next()).isFalse();
        rs.beforeFirst();
        assertThat(rs.next()).isTrue();
        return rs;
    }

    private static List<Integer> readAll(ResultSet rs) throws SQLException {
        List<Integer> values = new ArrayList<>();
        while (rs.next()) {
            values.add(rs.getInt(1));
        }
        return values;
    }

    @Test
    void beforeFirstKeepsUnreadRows() throws Exception {
        ResultSet rs = this.statement.executeQuery(THREE_ROWS);
        rs.beforeFirst();
        assertThat(rs.isBeforeFirst()).isTrue();
        assertThat(rs.next()).isTrue();
        assertThat(rs.getInt(1)).isEqualTo(1);
        rs.beforeFirst();
        assertThat(rs.isBeforeFirst()).isTrue();
        assertThat(rs.getRow()).isZero();
        assertThat(rs.next()).isTrue();
        assertThat(rs.getInt(1)).isEqualTo(1);
        assertThat(rs.getRow()).isEqualTo(1);
        assertThat(rs.isLast()).isFalse();
        assertThat(rs.next()).isTrue();
        assertThat(rs.getRow()).isEqualTo(2);
        rs.beforeFirst();
        assertThat(readAll(rs)).containsExactly(1, 2, 3);
        assertThat(rs.isAfterLast()).isTrue();
        assertThat(rs.next()).isFalse();
        rs.beforeFirst();
        assertThat(readAll(rs)).containsExactly(1, 2, 3);
    }

    @Test
    void eachResultRowFiresOncePerRowWhenRewoundEarly() throws Exception {
        List<Integer> rows = new ArrayList<>();
        open(ProxyDataSourceBuilder.create(this.hsql).repeatableReadResultSet()
                .eachResultRow(ctx -> rows.add(ctx.getRowNumber())).build());
        ResultSet rs = this.statement.executeQuery(THREE_ROWS);
        rs.next();
        rs.beforeFirst();
        assertThat(readAll(rs)).containsExactly(1, 2, 3);
        rs.beforeFirst();
        assertThat(readAll(rs)).containsExactly(1, 2, 3);
        assertThat(rows).containsExactly(1, 2, 3);
    }

    @Test
    void duplicateLabels() throws Exception {
        String columns = "1 as a, 2 as a, 3 as b";
        ResultSet rs = query(columns);
        rs.next();
        assertThat(rs.getInt(3)).isEqualTo(3);
        assertThat(rs.getInt("a")).isEqualTo(1);

        rs = replay(columns, null);
        assertThat(rs.getInt(3)).isEqualTo(3);
        assertThat(rs.getInt(2)).isEqualTo(2);
        assertThat(rs.getInt("a")).isEqualTo(1);
        assertThat(rs.getInt("b")).isEqualTo(3);
    }

    @Test
    void nullReadAsPrimitive() throws Exception {
        for (Read first : new Read[]{null, rs -> rs.getInt(1), rs -> rs.getObject(1), rs -> rs.getString(1)}) {
            ResultSet rs = replay("cast(null as int), cast(null as boolean), 0", first);
            assertThat(rs.getInt(1)).isZero();
            assertThat(rs.wasNull()).isTrue();
            assertThat(rs.getInt(3)).isZero();
            assertThat(rs.wasNull()).isFalse();
            assertThat(rs.getDouble(1)).isZero();
            assertThat(rs.getBoolean(2)).isFalse();
            assertThat(rs.wasNull()).isTrue();
            assertThat(rs.getObject(1)).isNull();
            assertThat(rs.getString(1)).isNull();
            assertThat(rs.getTimestamp(1)).isNull();
        }
    }

    @Test
    void typedReadKeepsTheOriginalValue() throws Exception {
        ResultSet rs = replay("cast(3.75 as decimal(5,2))", r -> r.getInt(1));
        assertThat(rs.getInt(1)).isEqualTo(3);
        assertThat(rs.getDouble(1)).isEqualTo(3.75);
        assertThat(rs.getBigDecimal(1)).isEqualTo(new BigDecimal("3.75"));
        assertThat(rs.getObject(1)).isEqualTo(new BigDecimal("3.75"));
        assertThat(rs.getString(1)).isEqualTo("3.75");
    }

    @Test
    void replayWithAnotherGetter() throws Exception {
        for (Read first : new Read[]{null, rs -> rs.getString(1), rs -> rs.getObject(1)}) {
            ResultSet rs = replay("cast(5 as int), '42', true, 'abc', cast(300 as int)", first);
            assertThat(rs.getInt(1)).isEqualTo(5);
            assertThat(rs.getLong(1)).isEqualTo(5L);
            assertThat(rs.getShort(1)).isEqualTo((short) 5);
            assertThat(rs.getByte(1)).isEqualTo((byte) 5);
            assertThat(rs.getFloat(1)).isEqualTo(5f);
            assertThat(rs.getString(1)).isEqualTo("5");
            assertThat(rs.getBigDecimal(1)).isEqualTo(new BigDecimal("5"));
            assertThat(rs.getBoolean(1)).isTrue();
            assertThat(rs.getObject(1, Long.class)).isEqualTo(5L);
            assertThat(rs.getObject(1, String.class)).isEqualTo("5");
            assertThat(rs.getInt(2)).isEqualTo(42);
            assertThat(rs.getInt(3)).isEqualTo(1);
            assertThatThrownBy(() -> rs.getInt(4)).isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> rs.getBoolean(4)).isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> rs.getTimestamp(1)).isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> rs.getArray(1)).isInstanceOf(SQLException.class);
            assertThatThrownBy(() -> rs.getByte(5)).isInstanceOf(SQLException.class);  // no silent overflow
        }
    }

    @Test
    void replayTimestamp() throws Exception {
        String columns = "timestamp '2024-01-02 03:04:05'";
        Calendar tokyo = Calendar.getInstance(TimeZone.getTimeZone("Asia/Tokyo"));
        Calendar lima = Calendar.getInstance(TimeZone.getTimeZone("America/Lima"));
        ResultSet plain;
        List<Object> expected = new ArrayList<>();
        try (Connection c = this.hsql.getConnection(); Statement st = c.createStatement()) {
            plain = st.executeQuery("select " + columns + " from (values(0))");
            plain.next();
            for (Calendar calendar : new Calendar[]{tokyo, lima}) {
                expected.add(plain.getTimestamp(1, calendar));
            }
        }
        for (Read first : new Read[]{null, rs -> rs.getString(1), rs -> rs.getTimestamp(1, tokyo)}) {
            ResultSet rs = replay(columns, first);
            List<Object> actual = new ArrayList<>();
            for (Calendar calendar : new Calendar[]{tokyo, lima}) {
                actual.add(rs.getTimestamp(1, calendar));
            }
            assertThat(actual).isEqualTo(expected);
            assertThat(rs.getTimestamp(1)).isEqualTo(Timestamp.valueOf("2024-01-02 03:04:05"));
            assertThat(rs.getDate(1)).isEqualTo(Date.valueOf("2024-01-02"));
            assertThat(rs.getTime(1)).isEqualTo(Time.valueOf("03:04:05"));
            assertThat(rs.getObject(1, LocalDateTime.class)).isEqualTo(LocalDateTime.of(2024, 1, 2, 3, 4, 5));
            assertThat(rs.getObject(1, LocalDate.class)).isEqualTo(LocalDate.of(2024, 1, 2));
        }
    }

    @Test
    void replayedTextIsTheDriversText() throws Exception {
        for (Read first : new Read[]{null, rs -> rs.getObject(1)}) {
            ResultSet rs = replay("timestamp '2024-01-02 03:04:05', true, 'abc'", first);
            assertThat(rs.getString(1)).isEqualTo("2024-01-02 03:04:05");
            assertThat(rs.getObject(1, String.class)).isEqualTo("2024-01-02 03:04:05");
            assertThat(rs.getString(2)).isEqualTo("TRUE");
            assertThat(rs.getBytes(3)).containsExactly('a', 'b', 'c');
        }
    }

    @Test
    void replayVendorTimestamp() throws Exception {
        replayVendorTimestamp(new oracle.sql.TIMESTAMPTZ());
        replayVendorTimestamp(new microsoft.sql.DateTimeOffset());
    }

    private void replayVendorTimestamp(Object vendorValue) throws Exception {
        Timestamp timestamp = Timestamp.valueOf("2024-01-02 03:04:05");
        ResultSet target = mock(ResultSet.class);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(target.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnCount()).thenReturn(1);
        when(metaData.getColumnLabel(1)).thenReturn("A");
        when(target.next()).thenReturn(true, false);
        when(target.getObject(1)).thenReturn(vendorValue);
        when(target.getTimestamp(1)).thenReturn(timestamp);
        when(target.getString(1)).thenReturn("2024-01-02 03:04:05.0 +5:00");
        OffsetDateTime dateTime = OffsetDateTime.parse("2024-01-02T03:04:05+05:00");
        when(target.getObject(1, OffsetDateTime.class)).thenReturn(dateTime);
        when(target.getObject(1, OffsetTime.class)).thenReturn(dateTime.toOffsetTime());
        ResultSet rs = repeatableRead(target);
        rs.next();
        rs.beforeFirst();
        rs.next();
        assertThat(rs.getObject(1)).isSameAs(vendorValue);
        assertThat(rs.getObject(1, OffsetDateTime.class)).isEqualTo(dateTime);  // Hibernate reads these on Oracle
        assertThat(rs.getObject(1, OffsetTime.class)).isEqualTo(dateTime.toOffsetTime());
        assertThat(rs.getObject(1, vendorValue.getClass())).isSameAs(vendorValue);
        assertThat(rs.getTimestamp(1)).isEqualTo(timestamp);
        assertThat(rs.getDate(1)).isEqualTo(Date.valueOf("2024-01-02"));
        assertThat(rs.getObject(1, LocalDateTime.class)).isEqualTo(timestamp.toLocalDateTime());
        assertThat(rs.getString(1)).isEqualTo("2024-01-02 03:04:05.0 +5:00");
    }

    /** As PostgreSQL does for timestamptz: a Timestamp from getObject(), and the Calendar does not matter. */
    @Test
    void replayTimestampWithTimeZone() throws Exception {
        Instant instant = Instant.parse("2024-01-01T22:04:05Z");
        ResultSet target = mock(ResultSet.class);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(target.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnCount()).thenReturn(1);
        when(metaData.getColumnLabel(1)).thenReturn("A");
        when(target.next()).thenReturn(true, false);
        when(target.getObject(1)).thenReturn(Timestamp.from(instant));
        when(target.getTimestamp(eq(1), any(Calendar.class))).thenReturn(Timestamp.from(instant));
        ResultSet rs = repeatableRead(target);
        rs.next();
        rs.beforeFirst();
        rs.next();
        for (String zone : new String[]{"UTC", "Asia/Tokyo", "America/Lima"}) {
            assertThat(rs.getTimestamp(1, Calendar.getInstance(TimeZone.getTimeZone(zone)))).isEqualTo(Timestamp.from(instant));
        }
        assertThat(rs.getObject(1, OffsetDateTime.class).toInstant()).isEqualTo(instant);
        assertThat(rs.getObject(1, Instant.class)).isEqualTo(instant);
    }

    private ResultSet repeatableRead(ResultSet target) {
        ProxyConfig config = ProxyConfig.Builder.create().resultSetProxyMode(ResultSetProxyMode.REPEATABLE_READ).build();
        return JdbcProxies.createResultSet(target, List.of(), new ConnectionInfo(), this.statement, config);
    }

    @Test
    void invalidColumnOnReplay() throws Exception {
        ResultSet rs = replay("5 as a", null);
        for (int index : new int[]{-1, 0, 2}) {
            assertThatThrownBy(() -> rs.getInt(index)).isInstanceOf(SQLException.class);
        }
        assertThatThrownBy(() -> rs.getInt("b")).isInstanceOf(SQLException.class);
    }

    @Test
    void returnedValuesAreCopies() throws Exception {
        ResultSet rs = replay("cast(X'0102' as varbinary(9)), timestamp '2024-01-02 03:04:05'", r -> {
            r.getBytes(1)[0] = 99;
            r.getTimestamp(2).setTime(0);
            return null;
        });
        assertThat(rs.getBytes(1)).containsExactly(1, 2);
        rs.getBytes(1)[0] = 99;
        assertThat(rs.getBytes(1)).containsExactly(1, 2);
        rs.getTimestamp(2).setTime(0);
        assertThat(rs.getTimestamp(2)).isEqualTo(Timestamp.valueOf("2024-01-02 03:04:05"));
    }

    @Test
    void streamsCanBeReadAgain() throws Exception {
        String columns = "cast(X'0102' as varbinary(9)), cast('hello' as varchar(9)), cast('hello' as clob)";
        for (boolean readFirst : new boolean[]{true, false}) {
            ResultSet rs = replay(columns, !readFirst ? null : r -> {
                assertThat(bytes(r.getBinaryStream(1))).containsExactly(1, 2);
                assertThat(text(r.getCharacterStream(2))).isEqualTo("hello");
                return text(r.getCharacterStream(3));
            });
            for (int i = 0; i < 2; i++) {
                assertThat(bytes(rs.getBinaryStream(1))).containsExactly(1, 2);
                assertThat(rs.getBytes(1)).containsExactly(1, 2);
                assertThat(text(rs.getCharacterStream(2))).isEqualTo("hello");
                assertThat(new String(bytes(rs.getAsciiStream(2)))).isEqualTo("hello");
                assertThat(text(rs.getCharacterStream(3))).isEqualTo("hello");
                assertThat(rs.getString(3)).isEqualTo("hello");
            }
        }
    }

    private static byte[] bytes(InputStream stream) throws Exception {
        return stream.readAllBytes();
    }

    private static String text(Reader reader) throws Exception {
        StringWriter writer = new StringWriter();
        reader.transferTo(writer);
        return writer.toString();
    }

    @Test
    void labelLookupIgnoresDefaultLocale() throws Exception {
        ResultSet rs = replay("5 as id", null);
        Locale before = Locale.getDefault();
        Locale.setDefault(new Locale("tr"));
        try {
            assertThat(rs.getInt("id")).isEqualTo(5);
        } finally {
            Locale.setDefault(before);
        }
    }

    /** Some drivers read a column only once: a typed first-pass read must not fail then. */
    @Test
    void driverThatReadsAColumnOnce() throws Exception {
        ResultSet target = mock(ResultSet.class);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(target.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnCount()).thenReturn(1);
        when(metaData.getColumnLabel(1)).thenReturn("A");
        when(target.next()).thenReturn(true, false);
        when(target.getString(1)).thenReturn("5");
        when(target.getObject(1)).thenThrow(new SQLException("already read"));
        ResultSet rs = repeatableRead(target);
        assertThat(rs.next()).isTrue();
        assertThat(rs.getString(1)).isEqualTo("5");
        assertThat(rs.next()).isFalse();
        rs.beforeFirst();
        assertThat(rs.next()).isTrue();
        assertThat(rs.getString(1)).isEqualTo("5");
        assertThat(rs.getInt(1)).isEqualTo(5);
    }

    /** Hibernate runs {@code INSERT ... RETURNING} as execute() + getResultSet(). */
    @Test
    void listenerReadsResultSetOfExecuteFirst() throws Exception {
        List<Object> seen = new ArrayList<>();
        open(ProxyDataSourceBuilder.create(this.hsql).repeatableReadResultSet().afterMethod(ctx -> {
            if ("getResultSet".equals(ctx.getMethod().getName())) {
                try {
                    ResultSet rs = (ResultSet) ctx.getResult();
                    while (rs.next()) {
                        seen.add(rs.getString(1));
                    }
                    rs.beforeFirst();
                } catch (SQLException ex) {
                    throw new IllegalStateException(ex);
                }
            }
        }).build());
        this.statement.execute(THREE_ROWS);
        assertThat(readAll(this.statement.getResultSet())).containsExactly(1, 2, 3);
        assertThat(seen).containsExactly("1", "2", "3");
    }

    @Test
    void eachResultRowSeesResultSetOfExecute() throws Exception {
        List<Object> seen = new ArrayList<>();
        open(ProxyDataSourceBuilder.create(this.hsql).proxyResultSet().eachResultRow(ctx -> {
            try {
                seen.add(ctx.getProxyResultSet().getString(1));
            } catch (SQLException ex) {
                throw new IllegalStateException(ex);
            }
        }).build());
        this.statement.execute(THREE_ROWS);
        assertThat(readAll(this.statement.getResultSet())).containsExactly(1, 2, 3);
        assertThat(seen).containsExactly("1", "2", "3");
    }

    private static ResultSet oneColumnTarget() throws SQLException {
        ResultSet target = mock(ResultSet.class);
        ResultSetMetaData metaData = mock(ResultSetMetaData.class);
        when(target.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnCount()).thenReturn(1);
        when(metaData.getColumnLabel(1)).thenReturn("A");
        when(target.next()).thenReturn(true, false);
        return target;
    }

    private static void rewindToFirstRow(ResultSet rs) throws SQLException {
        assertThat(rs.next()).isTrue();
        assertThat(rs.next()).isFalse();
        rs.beforeFirst();
        assertThat(rs.next()).isTrue();
    }

    /** MySQL zero dates and PostgreSQL money: getObject() fails, getString() works. */
    @Test
    void unreadColumnThatGetObjectCannotRead() throws Exception {
        ResultSet target = oneColumnTarget();
        when(target.getObject(1)).thenThrow(new SQLException("Zero date value prohibited"));
        when(target.getString(1)).thenReturn("0000-00-00");
        ResultSet rs = repeatableRead(target);
        rewindToFirstRow(rs);
        assertThat(rs.getString(1)).isEqualTo("0000-00-00");
        assertThatThrownBy(() -> rs.getTimestamp(1)).isInstanceOf(SQLException.class);
    }

    @Test
    void unreadColumnThatTheDriverCannotReadFailsOnlyWhenRead() throws Exception {
        SQLException failure = new SQLException("unsupported type");
        ResultSet target = oneColumnTarget();
        when(target.getObject(1)).thenThrow(failure);
        when(target.getString(1)).thenThrow(new SQLException("unsupported type too"));
        ResultSet rs = repeatableRead(target);
        rewindToFirstRow(rs);
        assertThatThrownBy(() -> rs.getObject(1)).isInstanceOf(SQLException.class).hasCause(failure);
        assertThatThrownBy(() -> rs.getInt(1)).isInstanceOf(SQLException.class).hasCause(failure);
    }

    /** PostgreSQL formats float8, interval, hstore, ... differently from the Java object's toString(). */
    @Test
    void replayedTextOfOtherTypesIsTheDriversText() throws Exception {
        ResultSet target = oneColumnTarget();
        when(target.getObject(1)).thenReturn(1e10);
        when(target.getString(1)).thenReturn("10000000000");
        ResultSet rs = repeatableRead(target);
        rewindToFirstRow(rs);
        assertThat(rs.getString(1)).isEqualTo("10000000000");
        assertThat(rs.getDouble(1)).isEqualTo(1e10);
    }

    /** PostgreSQL 'infinity' is the same for every zone, which says nothing about the column. */
    @Test
    void infiniteTimestampDoesNotDecideTheColumnsZoneHandling() throws Exception {
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        Timestamp infinity = new Timestamp(9223372036825200000L);
        ResultSet target = oneColumnTarget();
        when(target.next()).thenReturn(true, true, false);
        when(target.getObject(1)).thenReturn(infinity, Timestamp.valueOf("2024-01-02 03:04:05"));
        when(target.getTimestamp(eq(1), any(Calendar.class))).thenReturn(infinity, new Timestamp(0));
        ResultSet rs = repeatableRead(target);
        while (rs.next()) {
            // only cache
        }
        rs.beforeFirst();
        rs.next();
        assertThat(rs.getTimestamp(1, utc)).isEqualTo(infinity);
        rs.next();
        assertThat(rs.getTimestamp(1, utc).toInstant()).isEqualTo(Instant.parse("2024-01-02T03:04:05Z"));
    }

    /** HSQLDB and H2 also find a column by its name when it has another label. */
    @Test
    void columnNameThatTheDriverAccepts() throws Exception {
        try (Statement st = this.connection.createStatement()) {
            ResultSet rs = st.executeQuery("select id as x from emp order by id");
            assertThat(rs.next()).isTrue();
            int id = rs.getInt("id");
            assertThat(id).isEqualTo(rs.getInt("x"));
            rs.beforeFirst();
            assertThat(rs.next()).isTrue();
            assertThat(rs.getInt("id")).isEqualTo(id);
        }
    }

    /** Oracle returns such a result set from getGeneratedKeys() when no keys were requested. */
    @Test
    void emptyResultSetWithoutMetaData() throws Exception {
        ResultSet target = mock(ResultSet.class);
        when(target.getMetaData()).thenThrow(new SQLException("Unsupported feature: getMetaData"));
        ResultSet rs = repeatableRead(target);
        assertThat(rs.next()).isFalse();
        rs.beforeFirst();
        assertThat(rs.next()).isFalse();
    }

    @Test
    void generatedKeysOfThePreviousExecutionAreNotReported() throws Exception {
        List<Object> keys = new ArrayList<>();
        open(ProxyDataSourceBuilder.create(this.hsql).autoRetrieveGeneratedKeysWithRepeatableReadProxy(false)
                .afterQuery(ctx -> keys.add(ctx.getGeneratedKeys())).build());
        this.statement.execute("create table keys_test(id int generated always as identity primary key, a int)");
        keys.clear();
        this.statement.executeUpdate("insert into keys_test(a) values(1)", Statement.RETURN_GENERATED_KEYS);
        this.statement.executeUpdate("update keys_test set a = 2");
        assertThat(keys).hasSize(2);
        assertThat(keys.get(0)).isNotNull();
        assertThat(keys.get(1)).isNull();
    }

    /** jOOQ reads byte[] with getBlob() on H2; Hibernate and jOOQ read large text with getClob(). */
    @Test
    void replayBinaryAndTextAsLobs() throws Exception {
        ResultSet rs = replay("cast(X'0102' as varbinary(9)), cast('hello' as varchar(9)), cast(X'' as varbinary(9)), cast('' as varchar(9))", null);
        assertThat(rs.getBlob(1).getBytes(1, 2)).containsExactly(1, 2);
        assertThat(bytes(rs.getBlob(1).getBinaryStream())).containsExactly(1, 2);
        assertThat(rs.getClob(2).getSubString(1, 5)).isEqualTo("hello");
        assertThat(text(rs.getClob(2).getCharacterStream())).isEqualTo("hello");
        assertThat(rs.getBlob(3).getBytes(1, 0)).isEmpty();
        assertThat(rs.getClob(4).getSubString(1, 0)).isEmpty();
    }

    /** Hibernate reads {@code @Lob} on PostgreSQL with getBlob()/getClob(); getObject() gives the large object's id. */
    @Test
    void replayPostgresLargeObject() throws Exception {
        Blob blob = mock(Blob.class);
        Clob clob = mock(Clob.class);
        ResultSet target = oneColumnTarget();
        when(target.getMetaData().getColumnTypeName(1)).thenReturn("oid");
        when(target.getObject(1)).thenReturn(16384L);
        when(target.getBlob(1)).thenReturn(blob);
        when(target.getClob(1)).thenReturn(clob);
        ResultSet rs = repeatableRead(target);
        rewindToFirstRow(rs);
        assertThat(rs.getBlob(1)).isSameAs(blob);
        assertThat(rs.getClob(1)).isSameAs(clob);
        assertThat(rs.getLong(1)).isEqualTo(16384L);
    }

    /** A native query in Hibernate reads a UUID as bytes on H2 and HSQLDB. */
    @Test
    void replayUuidAsBytes() throws Exception {
        String uuid = "6f0c2ff4-5c0f-4f0e-9b0a-0a0a0a0a0a0a";
        ResultSet rs = replay("cast('" + uuid + "' as uuid)", null);
        assertThat(rs.getObject(1)).isEqualTo(UUID.fromString(uuid));
        assertThat(rs.getBytes(1)).hasSize(16).startsWith(0x6f, 0x0c);
    }

    /** H2 returns JSON as byte[]; jOOQ reads it with getString(). */
    @Test
    void replayedTextOfNonBinaryColumnReturnedAsBytes() throws Exception {
        ResultSet target = oneColumnTarget();
        when(target.getMetaData().getColumnType(1)).thenReturn(Types.OTHER);
        when(target.getObject(1)).thenReturn("{}".getBytes());
        when(target.getString(1)).thenReturn("{}");
        ResultSet rs = repeatableRead(target);
        rewindToFirstRow(rs);
        assertThat(rs.getString(1)).isEqualTo("{}");
        assertThat(rs.getBytes(1)).isEqualTo("{}".getBytes());
    }

}
