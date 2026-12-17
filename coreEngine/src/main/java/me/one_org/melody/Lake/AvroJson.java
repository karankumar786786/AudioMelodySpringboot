package me.one_org.melody.Lake;

import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.avro.LogicalType;
import org.apache.avro.LogicalTypes;
import org.apache.avro.Schema;
import org.apache.avro.generic.IndexedRecord;
import org.apache.avro.specific.SpecificData;
import org.apache.avro.specific.SpecificRecord;

/**
 * Avro event ko saade JSON (Map) me badalta hai - lake ki har line ke liye.
 *
 * <p>Avro ka apna JsonEncoder unions ko {"string": "x"} jaisa lapet deta hai, jo DuckDB/pandas me padhna
 * mushkil hai. Yahan seedha value: field naam schema jaise (snake_case), timestamp ISO string, Utf8 -> String.
 */
public final class AvroJson {

    private AvroJson() {}

    /** Record ke saare fields, schema ke order me. */
    public static Map<String, Object> toMap(IndexedRecord record) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Schema.Field f : record.getSchema().getFields()) {
            out.put(f.name(), value(record.get(f.pos())));
        }
        return out;
    }

    // ---- Ulta: lake ki JSON line -> Avro event (hourly job ke liye) ---------------------------------

    /** Activity events isi package me hain (listening, engagement, social - sab me.oneorg.melody.events). */
    static final String EVENTS_PACKAGE = "me.oneorg.melody.events.";

    /**
     * Type naam (jaise "PlayEvent") aur fields se asli Avro event. Pata na ho to null - purane/naye event
     * types se job atakna nahi chahiye.
     */
    public static SpecificRecord fromMap(String type, Map<String, Object> fields) {
        Schema schema = schemaOf(type);
        return schema == null ? null : (SpecificRecord) record(schema, fields);
    }

    private static Schema schemaOf(String type) {
        if (type == null || !type.matches("[A-Za-z0-9_]+")) return null;
        try {
            Class<?> c = Class.forName(EVENTS_PACKAGE + type);
            return SpecificData.get().getSchema(c);
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    private static Object record(Schema schema, Map<?, ?> fields) {
        SpecificRecord r = (SpecificRecord) SpecificData.get().newRecord(null, schema);
        for (Schema.Field f : schema.getFields()) {
            Object raw = fields.containsKey(f.name()) ? fields.get(f.name()) : null;
            r.put(f.pos(), raw == null && !fields.containsKey(f.name()) && f.hasDefaultValue()
                    ? SpecificData.get().getDefaultValue(f)
                    : read(f.schema(), raw));
        }
        return r;
    }

    /** toMap ka ulta: ISO string -> Instant/LocalDate, symbol -> enum, union me pehla mel khaata branch. */
    static Object read(Schema s, Object v) {
        if (s.getType() == Schema.Type.UNION) {
            if (v == null) return null;
            for (Schema branch : s.getTypes()) {
                if (branch.getType() != Schema.Type.NULL) {
                    try {
                        return read(branch, v);
                    } catch (RuntimeException ignored) {
                        // agla branch try karo
                    }
                }
            }
            throw new IllegalArgumentException("No union branch fits " + v);
        }
        if (v == null) return null;
        LogicalType logical = s.getLogicalType();
        if (logical instanceof LogicalTypes.TimestampMillis || logical instanceof LogicalTypes.TimestampMicros) {
            return Instant.parse(v.toString());
        }
        if (logical instanceof LogicalTypes.Date) return LocalDate.parse(v.toString());
        return switch (s.getType()) {
            case RECORD -> record(s, (Map<?, ?>) v);
            case ARRAY -> {
                List<Object> out = new ArrayList<>();
                for (Object o : (Collection<?>) v) out.add(read(s.getElementType(), o));
                yield out;
            }
            case MAP -> {
                Map<String, Object> out = new LinkedHashMap<>();
                ((Map<?, ?>) v).forEach((k, val) -> out.put(String.valueOf(k), read(s.getValueType(), val)));
                yield out;
            }
            case ENUM -> SpecificData.get().createEnum(v.toString(), s);
            case STRING -> v.toString();
            case INT -> ((Number) v).intValue();
            case LONG -> ((Number) v).longValue();
            case FLOAT -> ((Number) v).floatValue();
            case DOUBLE -> ((Number) v).doubleValue();
            case BOOLEAN -> (Boolean) v;
            case BYTES -> ByteBuffer.wrap(Base64.getDecoder().decode(v.toString()));
            default -> throw new IllegalArgumentException("Unsupported Avro type " + s.getType());
        };
    }

    static Object value(Object v) {
        if (v == null || v instanceof Boolean || v instanceof Number) return v;
        if (v instanceof CharSequence s) return s.toString();
        if (v instanceof IndexedRecord r) return toMap(r);
        if (v instanceof TemporalAccessor t) return t.toString();   // Instant, LocalDate
        if (v instanceof ByteBuffer b) {
            ByteBuffer copy = b.duplicate();
            byte[] bytes = new byte[copy.remaining()];
            copy.get(bytes);
            return Base64.getEncoder().encodeToString(bytes);
        }
        if (v instanceof Collection<?> c) {
            var list = new ArrayList<>(c.size());
            for (Object o : c) list.add(value(o));
            return list;
        }
        if (v instanceof Map<?, ?> m) {
            Map<String, Object> map = new LinkedHashMap<>();
            m.forEach((k, val) -> map.put(String.valueOf(k), value(val)));
            return map;
        }
        return v.toString();   // enums, fixed
    }
}
