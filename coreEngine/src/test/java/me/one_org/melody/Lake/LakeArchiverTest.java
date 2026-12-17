package me.one_org.melody.Lake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.GZIPInputStream;

import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.apache.kafka.common.record.TimestampType;
import org.junit.jupiter.api.Test;

import me.oneorg.melody.events.EventIds;
import me.oneorg.melody.events.PlayEvent;
import me.oneorg.melody.events.Topics;

/**
 * Unit test: LakeArchiver bina Kafka/S3 ke. Fake store, mock consumer, aur ghadi jo hum aage badhate hain.
 * Sabse zaroori baat jo yahan pakki karte hain: offset commit sirf upload ke BAAD, aur fail pe seek wapas.
 */
class LakeArchiverTest {

    static final Instant T0 = Instant.parse("2026-12-17T05:10:00Z");
    static final TopicPartition TP = new TopicPartition(Topics.ACTIVITY, 0);

    /** Ghadi jise test aage badha sake. */
    static class MovingClock extends Clock {
        Instant now = T0;
        public ZoneOffset getZone() { return ZoneOffset.UTC; }
        public Clock withZone(java.time.ZoneId zone) { return this; }
        public Instant instant() { return now; }
    }

    /** Bucket ki jagah: rakhe hue files, aur chaaho to har put fail. */
    static class FakeStore implements LakeStore {
        final Map<String, byte[]> files = new LinkedHashMap<>();
        int attempts;
        boolean failing;
        public void put(String key, byte[] body) {
            attempts++;
            if (failing) throw new RuntimeException("bucket down");
            files.put(key, body);
        }
        public List<String> list(String prefix, String startAfter) { return List.copyOf(files.keySet()); }
        public byte[] get(String key) { return files.get(key); }
    }

    final MovingClock clock = new MovingClock();
    final FakeStore store = new FakeStore();
    @SuppressWarnings("unchecked")
    final Consumer<Object, Object> consumer = mock(Consumer.class);

    LakeArchiver archiver(int maxEvents) {
        return new LakeArchiver(store, "lake/activity/", Duration.ofMinutes(5), maxEvents, clock, Duration.ZERO);
    }

    static ConsumerRecord<String, SpecificRecord> play(long offset, Instant kafkaTime) {
        PlayEvent e = PlayEvent.newBuilder()
                .setMeta(EventIds.meta("e" + offset, kafkaTime, kafkaTime, "web"))
                .setUserId("u1").setSongId("s1").setListenedRatio(0.75).build();
        return new ConsumerRecord<>(Topics.ACTIVITY, 0, offset, kafkaTime.toEpochMilli(), TimestampType.CREATE_TIME,
                -1, -1, "u1", e, new RecordHeaders(), Optional.empty());
    }

    static List<String> lines(byte[] gz) throws IOException {
        try (var in = new GZIPInputStream(new ByteArrayInputStream(gz))) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
    }

    @Test
    void holdsEventsUntilTheIntervalThenUploadsBeforeCommitting() throws Exception {
        LakeArchiver a = archiver(5000);
        a.onBatch(List.of(play(10, T0), play(11, T0.plusSeconds(5))), consumer);

        // 5 minute nahi hue: na file, na commit (Kafka bookmark wahi rehta hai)
        assertThat(store.files).isEmpty();
        verify(consumer, never()).commitSync(any(Map.class));

        clock.now = T0.plusSeconds(300);
        a.flushDue(consumer);

        String key = "lake/activity/date=2026-12-17/hour=05/p0-00000000000000000010.jsonl.gz";
        assertThat(store.files).containsOnlyKeys(key);
        verify(consumer).commitSync(Map.of(TP, new OffsetAndMetadata(12)));
        List<String> lines = lines(store.files.get(key));
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0))
                .contains("\"type\":\"PlayEvent\"", "\"offset\":10", "\"song_id\":\"s1\"",
                        "\"occurred_at\":\"2026-12-17T05:10:00Z\"", "\"duration_ms\":null");
        assertThat(a.hasBatch(0)).isFalse();
    }

    @Test
    void aNewHourClosesTheOldFile() {
        LakeArchiver a = archiver(5000);
        Instant late = Instant.parse("2026-12-17T05:59:59Z");
        a.onBatch(List.of(play(10, late), play(11, late.plusSeconds(2))), consumer);

        assertThat(store.files).containsOnlyKeys("lake/activity/date=2026-12-17/hour=05/p0-00000000000000000010.jsonl.gz");
        verify(consumer).commitSync(Map.of(TP, new OffsetAndMetadata(11)));
        assertThat(a.hasBatch(0)).isTrue();   // 06:00 wala event naye batch me, abhi bheja nahi
    }

    @Test
    void flushesRightAwayWhenTheBatchIsFull() {
        LakeArchiver a = archiver(2);
        a.onBatch(List.of(play(10, T0), play(11, T0)), consumer);
        assertThat(store.files).hasSize(1);
        verify(consumer).commitSync(Map.of(TP, new OffsetAndMetadata(12)));
    }

    @Test
    void aFailedUploadRewindsAndNeverCommits() {
        LakeArchiver a = archiver(2);
        store.failing = true;
        a.onBatch(List.of(play(10, T0), play(11, T0)), consumer);

        assertThat(store.attempts).isEqualTo(LakeArchiver.UPLOAD_ATTEMPTS);
        verify(consumer).seek(TP, 10);   // wahi events dobara aayenge
        verify(consumer, never()).commitSync(any(Map.class));
        assertThat(a.hasBatch(0)).isFalse();
    }

    @Test
    void afterARewindTheRestOfThatPartitionIsSkippedInThisPoll() {
        LakeArchiver a = archiver(5000);
        store.failing = true;
        Instant late = Instant.parse("2026-12-17T05:59:59Z");
        a.onBatch(List.of(play(10, late), play(11, late.plusSeconds(2)), play(12, late.plusSeconds(3))), consumer);

        verify(consumer).seek(TP, 10);
        assertThat(a.hasBatch(0)).isFalse();   // 11 aur 12 seek ke baad dobara aayenge, buffer me nahi
    }

    @Test
    void revokeUploadsWhatItHasAndCommits() {
        LakeArchiver a = archiver(5000);
        a.onBatch(List.of(play(10, T0)), consumer);
        a.onPartitionsRevokedBeforeCommit(consumer, List.of(TP));

        assertThat(store.files).hasSize(1);
        verify(consumer).commitSync(Map.of(TP, new OffsetAndMetadata(11)));
    }

    @Test
    void revokeWithTheBucketDownDropsTheBufferWithoutSeeking() {
        LakeArchiver a = archiver(5000);
        store.failing = true;
        a.onBatch(List.of(play(10, T0)), consumer);
        a.onPartitionsRevokedBeforeCommit(consumer, new ArrayList<>(List.of(TP)));

        verify(consumer, never()).seek(any(TopicPartition.class), anyLong());
        verify(consumer, never()).commitSync(any(Map.class));
        assertThat(a.hasBatch(0)).isFalse();   // naya maalik committed offset (10) se padhega
    }
}
