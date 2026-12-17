package me.one_org.melody.Lake;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;

import tools.jackson.databind.json.JsonMapper;

/**
 * Ek partition ke events jo abhi bucket me nahi gaye. Ek batch = ek file, aur ek hi ghante ke (Kafka timestamp se).
 *
 * <p>Har line: {"type","partition","offset","kafka_ts","event":{...}}. offset se hourly job duplicate pehchanta hai.
 * File ki body memory me gzip hoti jaati hai, isliye hazaron events bhi kam RAM lete hain.
 */
final class LakeBatch {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH").withZone(ZoneOffset.UTC);

    final int partition;
    final long firstOffset;
    final Instant hour;
    final Instant startedAt;
    private long lastOffset;
    private int lines;
    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private final GZIPOutputStream gzip;

    LakeBatch(int partition, long firstOffset, Instant firstEventTime, Instant now) {
        this.partition = partition;
        this.firstOffset = firstOffset;
        this.lastOffset = firstOffset - 1;
        this.hour = firstEventTime.truncatedTo(ChronoUnit.HOURS);
        this.startedAt = now;
        try {
            this.gzip = new GZIPOutputStream(bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Kafka record ka time (ya na ho to abhi) - isi se file ka ghanta. */
    static Instant eventTime(ConsumerRecord<?, ?> r, Instant now) {
        return r.timestamp() > 0 ? Instant.ofEpochMilli(r.timestamp()) : now;
    }

    boolean sameHour(Instant eventTime) {
        return eventTime.truncatedTo(ChronoUnit.HOURS).equals(hour);
    }

    /** Record jodo. value null (padha nahi gaya) ho to line nahi, par offset aage badhta hai. */
    void add(ConsumerRecord<String, SpecificRecord> r) {
        lastOffset = r.offset();
        if (r.value() == null) return;
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("type", r.value().getSchema().getName());
        line.put("partition", r.partition());
        line.put("offset", r.offset());
        line.put("kafka_ts", Instant.ofEpochMilli(r.timestamp()).toString());
        line.put("event", AvroJson.toMap(r.value()));
        write(JSON.writeValueAsBytes(line));
        write(new byte[] {'\n'});
        lines++;
    }

    private void write(byte[] b) {
        try {
            gzip.write(b);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    long lastOffset() { return lastOffset; }
    int lines() { return lines; }

    /** Kitne records (padhe na gaye bhi) is batch me hain. */
    long records() { return lastOffset - firstOffset + 1; }

    /** lake/activity/date=2026-12-17/hour=05/p0-00000000000000018200.jsonl.gz - first offset se, retry pe wahi naam. */
    String key(String prefix) {
        return "%s/date=%s/hour=%s/p%d-%020d.jsonl.gz".formatted(
                prefix, DATE.format(hour), HOUR.format(hour), partition, firstOffset);
    }

    /** gzip band karke file ke bytes. Iske baad add mat karna. */
    byte[] finish() {
        try (OutputStream ignored = gzip) {
            // try-with-resources gzip ko close (finish) karta hai
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }
}
