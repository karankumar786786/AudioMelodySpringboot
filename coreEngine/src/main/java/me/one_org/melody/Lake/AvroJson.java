package me.one_org.melody.Lake;

import java.nio.ByteBuffer;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.avro.Schema;
import org.apache.avro.generic.IndexedRecord;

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
