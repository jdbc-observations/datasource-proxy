package net.ttddyy.dsproxy.internal;

import org.jspecify.annotations.Nullable;

import javax.sql.rowset.serial.SerialBlob;
import javax.sql.rowset.serial.SerialClob;
import javax.sql.rowset.serial.SerialException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.SQLXML;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Copies and converts the column values kept by {@link RepeatableReadCache}.
 *
 * @since 2.0.0
 */
final class CachedValues {

    private static final Set<String> TRUE_TEXTS = Set.of("true", "t", "1", "yes", "y", "on");
    private static final Set<String> FALSE_TEXTS = Set.of("false", "f", "0", "no", "n", "off");

    private CachedValues() {
    }

    /**
     * Value to keep in the cache: the content of a stream, a copy of a mutable value.
     */
    static @Nullable Object toCache(@Nullable Object value) throws SQLException {
        try {
            if (value instanceof InputStream stream) {
                return stream.readAllBytes();
            }
            if (value instanceof Reader reader) {
                StringWriter text = new StringWriter();
                reader.transferTo(text);
                return text.toString();
            }
        } catch (IOException ex) {
            throw new SQLException("Failed to read the column's stream", ex);
        }
        return copy(value);
    }

    private static @Nullable Object copy(@Nullable Object value) {
        if (value instanceof byte[] bytes) {
            return bytes.clone();
        }
        return value instanceof java.util.Date date ? date.clone() : value;
    }

    /**
     * Convert a cached value to what a getter returns.
     *
     * @param value   cached value
     * @param target  the getter's (boxed) type
     * @param zone    zone of the getter's {@code Calendar}, or {@code null}
     * @param instant whether a {@link Timestamp} value is a point in time (column with time zone), so that the zone
     *                does not change it
     * @throws SQLException when the value cannot be converted
     */
    static Object convert(Object value, Class<?> target, @Nullable ZoneId zone, boolean instant) throws SQLException {
        RuntimeException cause = null;
        try {
            Object converted = zone == null && target.isInstance(value) ? copy(value) : tryConvert(value, target, zone, instant);
            if (converted != null) {
                return converted;
            }
        } catch (ArithmeticException | IllegalArgumentException | DateTimeException ex) {
            cause = ex;
        }
        throw new SQLException("Cannot convert the cached " + value.getClass().getName() + " value to " + target.getName(), cause);
    }

    private static @Nullable Object tryConvert(Object value, Class<?> target, @Nullable ZoneId zone, boolean instant) throws SQLException {
        if (target == String.class) {
            return toText(value);
        } else if (target == Boolean.class) {
            return toBoolean(value);
        } else if (target == Double.class || target == Float.class) {
            Double number = value instanceof Number n ? (Double) n.doubleValue()
                    : value instanceof String text ? Double.valueOf(text.trim())
                    : value instanceof Boolean b ? (Double) (b ? 1d : 0d) : null;
            return number == null || target == Double.class ? number : (Object) number.floatValue();
        } else if (Number.class.isAssignableFrom(target)) {
            return toNumber(value, target);
        } else if (target == byte[].class) {
            return toBytes(value);
        } else if (target == InputStream.class) {
            byte[] bytes = toBytes(value);
            String text = bytes == null ? toText(value) : null;
            return bytes != null ? new ByteArrayInputStream(bytes)
                    : text != null ? new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)) : null;
        } else if (target == Reader.class) {
            String text = toText(value);
            return text == null ? null : new StringReader(text);
        } else if (target == Blob.class) {
            byte[] bytes = toBytes(value);
            return bytes == null ? null : new CachedBlob(bytes);
        } else if (target == Clob.class) {
            return value instanceof String text ? new CachedClob(text) : null;
        } else if (target == UUID.class) {
            return value instanceof String text ? UUID.fromString(text) : null;
        }
        return toDateTime(value, target, zone, instant);
    }

    /** {@link SerialBlob} fails for {@code getBytes(1, 0)} on an empty value; drivers do not. */
    private static final class CachedBlob extends SerialBlob {
        private static final long serialVersionUID = 1L;

        private CachedBlob(byte[] bytes) throws SQLException {
            super(bytes);
        }

        @Override
        public byte[] getBytes(long pos, int length) throws SerialException {
            return length == 0 ? new byte[0] : super.getBytes(pos, length);
        }
    }

    /** {@link SerialClob} fails for {@code getSubString(1, 0)} on an empty value; drivers do not. */
    private static final class CachedClob extends SerialClob {
        private static final long serialVersionUID = 1L;

        private CachedClob(String text) throws SQLException {
            super(text.toCharArray());
        }

        @Override
        public String getSubString(long pos, int length) throws SerialException {
            return length == 0 ? "" : super.getSubString(pos, length);
        }
    }

    private static @Nullable String toText(Object value) throws SQLException {
        if (value instanceof Clob clob) {
            return clob.length() == 0 ? "" : clob.getSubString(1, Math.toIntExact(clob.length()));
        }
        if (value instanceof SQLXML xml) {
            return xml.getString();
        }
        if (value instanceof byte[] || value instanceof Blob) {
            return null;
        }
        return value instanceof BigDecimal number ? number.toPlainString() : value.toString();
    }

    private static byte @Nullable [] toBytes(Object value) throws SQLException {
        if (value instanceof Blob blob) {
            return blob.length() == 0 ? new byte[0] : blob.getBytes(1, Math.toIntExact(blob.length()));
        }
        return value instanceof byte[] bytes ? bytes.clone()
                : value instanceof String text ? text.getBytes(StandardCharsets.UTF_8) : null;
    }

    private static @Nullable Boolean toBoolean(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue() != 0;
        }
        if (value instanceof String text) {
            String lower = text.trim().toLowerCase(Locale.ROOT);
            return TRUE_TEXTS.contains(lower) ? Boolean.TRUE : FALSE_TEXTS.contains(lower) ? Boolean.FALSE : null;
        }
        return null;
    }

    private static @Nullable Object toNumber(Object value, Class<?> target) {
        BigDecimal number;
        if (value instanceof Number || value instanceof String) {
            number = new BigDecimal(value.toString().trim());
        } else if (value instanceof Boolean b) {
            number = b ? BigDecimal.ONE : BigDecimal.ZERO;
        } else {
            return null;
        }
        if (target == BigDecimal.class) {
            return number;
        }
        BigInteger integer = number.toBigInteger();
        // xxxValueExact: out of range fails, as in a driver
        if (target == Integer.class) {
            return integer.intValueExact();
        } else if (target == Long.class) {
            return integer.longValueExact();
        } else if (target == Short.class) {
            return integer.shortValueExact();
        } else if (target == Byte.class) {
            return integer.byteValueExact();
        }
        return target == BigInteger.class ? integer : null;
    }

    private static @Nullable Object toDateTime(Object value, Class<?> target, @Nullable ZoneId calendarZone, boolean instant) {
        ZoneId zone = calendarZone != null ? calendarZone : ZoneId.systemDefault();
        Instant point = value instanceof OffsetDateTime dateTime ? dateTime.toInstant()
                : value instanceof ZonedDateTime dateTime ? dateTime.toInstant()
                : value instanceof Instant i ? i
                : instant && value instanceof Timestamp timestamp ? timestamp.toInstant() : null;
        LocalDateTime local = point != null ? LocalDateTime.ofInstant(point, zone)
                : value instanceof Timestamp timestamp ? timestamp.toLocalDateTime()
                : value instanceof java.util.Date date ? new Timestamp(date.getTime()).toLocalDateTime()
                : value instanceof LocalDateTime dateTime ? dateTime
                : value instanceof LocalDate date ? date.atStartOfDay()
                : value instanceof LocalTime time ? time.atDate(LocalDate.EPOCH) : null;
        if (local == null) {
            return null;
        }
        if (target == Timestamp.class) {
            return point != null ? Timestamp.from(point)
                    : calendarZone == null ? Timestamp.valueOf(local) : Timestamp.from(local.atZone(zone).toInstant());
        } else if (target == Date.class) {
            return calendarZone == null ? Date.valueOf(local.toLocalDate())
                    : new Date(local.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli());
        } else if (target == Time.class) {
            return new Time(local.toLocalTime().atDate(LocalDate.EPOCH).atZone(zone).toInstant().toEpochMilli());
        } else if (target == LocalDateTime.class) {
            return local;
        } else if (target == LocalDate.class) {
            return local.toLocalDate();
        } else if (target == LocalTime.class) {
            return local.toLocalTime();
        } else if (target == Instant.class) {
            return point != null ? point : local.atZone(zone).toInstant();
        } else if (target == OffsetDateTime.class) {
            return point != null ? point.atOffset(ZoneOffset.UTC) : local.atZone(zone).toOffsetDateTime();
        } else if (target == ZonedDateTime.class) {
            return point != null ? point.atZone(zone) : local.atZone(zone);
        }
        return null;
    }

}
