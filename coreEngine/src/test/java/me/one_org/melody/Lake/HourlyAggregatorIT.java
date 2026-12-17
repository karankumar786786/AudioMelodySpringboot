package me.one_org.melody.Lake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.apache.kafka.common.record.TimestampType;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.algolia.api.SearchClient;
import com.recombee.api_client.RecombeeClient;

import me.one_org.melody.Activity.ActivityTotals;
import me.oneorg.melody.events.EventIds;
import me.oneorg.melody.events.PlayEvent;
import me.oneorg.melody.events.SkipEvent;
import me.oneorg.melody.events.Topics;

/** Asli Postgres + memory wala bucket: lake files se totals, user_taste aur watermark. */
@Testcontainers(disabledWithoutDocker = true)
class HourlyAggregatorIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static final Instant T = Instant.parse("2026-12-17T10:20:00Z");
    static final String PREFIX = "lake/activity";

    JdbcTemplate jdbc;
    MemoryStore store;
    Map<Integer, Long> oldGroup;
    HourlyAggregator aggregator;

    /** Bucket ki jagah TreeMap - S3 bhi keys ko naam ke order me deta hai. */
    static class MemoryStore implements LakeStore {
        final TreeMap<String, byte[]> files = new TreeMap<>();

        @Override public void put(String key, byte[] bytes) { files.put(key, bytes); }

        @Override public List<String> list(String prefix, String startAfter) {
            return files.keySet().stream().filter(k -> k.startsWith(prefix))
                    .filter(k -> startAfter == null || k.compareTo(startAfter) > 0).toList();
        }

        @Override public byte[] get(String key) { return files.get(key); }
    }

    @BeforeEach
    void setUp() {
        var ds = DataSourceBuilder.create().url(POSTGRES.getJdbcUrl())
                .username(POSTGRES.getUsername()).password(POSTGRES.getPassword()).build();
        Flyway flyway = Flyway.configure().dataSource(ds).cleanDisabled(false)
                .locations("filesystem:../migration/src/main/resources/db/migration").load();
        flyway.clean();
        flyway.migrate();
        jdbc = new JdbcTemplate(ds);
        jdbc.update("""
                INSERT INTO songs (id, title, artist_name, duration, song_key, image_key, language, lrclib_id, status, job_id, genre)
                VALUES ('s1','One','A',200,'k','i','hi','0','ACTIVE','j1','Pop, Rock'),
                       ('s2','Two','B',200,'k','i','hi','0','ACTIVE','j2','Jazz')""");
        jdbc.update("INSERT INTO users (id, user_name, email) VALUES ('u1','a','a@x.com')");

        store = new MemoryStore();
        oldGroup = Map.of();
        var totals = new ActivityTotals(jdbc, mock(RecombeeClient.class), mock(SearchClient.class), "songs");
        aggregator = new HourlyAggregator(store, () -> oldGroup, totals, new UserTasteRepository(jdbc), jdbc,
                new TransactionTemplate(new DataSourceTransactionManager(ds)), PREFIX,
                Clock.fixed(T.plusSeconds(3600), ZoneOffset.UTC));
    }

    static ConsumerRecord<String, SpecificRecord> rec(long offset, SpecificRecord e) {
        return new ConsumerRecord<>(Topics.ACTIVITY, 0, offset, T.toEpochMilli(), TimestampType.CREATE_TIME,
                -1, -1, "u1", e, new RecordHeaders(), Optional.empty());
    }

    static PlayEvent play(long offset, String song, double ratio) {
        return PlayEvent.newBuilder().setMeta(EventIds.meta("p" + offset, T, T, "web"))
                .setUserId("u1").setSongId(song).setListenedRatio(ratio).setDurationMs(200_000L).build();
    }

    static SkipEvent skip(long offset, String song) {
        return SkipEvent.newBuilder().setMeta(EventIds.meta("k" + offset, T, T, "web"))
                .setUserId("u1").setSongId(song).setPositionMs(5_000L).build();
    }

    /** Archiver jaisi file: pehla offset se shuru, events ek ek offset pe. */
    void upload(long firstOffset, SpecificRecord... events) {
        LakeBatch batch = new LakeBatch(0, firstOffset, T, T);
        for (int i = 0; i < events.length; i++) batch.add(rec(firstOffset + i, events[i]));
        store.put(batch.key(PREFIX), batch.finish());
    }

    long streams(String song) {
        return jdbc.queryForList("SELECT total_streams FROM song_metadata WHERE song_id = ?", Long.class, song)
                .stream().findFirst().orElse(0L);
    }

    @Test
    void firstRunSkipsWhatTheOldConsumerAlreadyCounted() {
        oldGroup = Map.of(0, 1L); // offsets 0 aur 1 purana ActivityConsumer gin chuka
        upload(0, play(0, "s1", 1.0), play(1, "s1", 1.0), play(2, "s1", 0.95), skip(3, "s2"));

        HourlyAggregator.Result r = aggregator.run();

        assertThat(r).isEqualTo(new HourlyAggregator.Result(true, 1, 2, 1, 1, 1, false));
        assertThat(streams("s1")).isEqualTo(1);
        assertThat(jdbc.queryForMap("SELECT plays, skips FROM song_listen_daily WHERE song_id = 's1'"))
                .containsEntry("plays", 1L).containsEntry("skips", 0L);
        assertThat(jdbc.queryForObject("SELECT skips FROM song_listen_daily WHERE song_id = 's2'", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT last_offset FROM lake_watermark WHERE kafka_partition = 0", Long.class))
                .isEqualTo(3);
        UserTaste taste = new UserTasteRepository(jdbc).find("u1").orElseThrow();
        assertThat(taste.genreWeights()).containsEntry("Pop", 1.5).containsEntry("Rock", 1.5);
        assertThat(taste.recentSongIds()).containsExactly("s1");
        assertThat(taste.seedSongId()).isEqualTo("s1");
    }

    @Test
    void runningAgainCountsNothingTwiceAndPicksUpNewFiles() {
        upload(0, play(0, "s1", 1.0), play(1, "s1", 1.0));
        aggregator.run();
        HourlyAggregator.Result again = aggregator.run();
        assertThat(again.newEvents()).isZero();
        assertThat(streams("s1")).isEqualTo(2);

        upload(2, play(2, "s2", 0.95));
        // Retry me archiver ne pehli file dobara likhi (wahi key) - phir bhi double nahi
        upload(0, play(0, "s1", 1.0), play(1, "s1", 1.0));
        HourlyAggregator.Result next = aggregator.run();

        assertThat(next.newEvents()).isEqualTo(1);
        assertThat(streams("s1")).isEqualTo(2);
        assertThat(streams("s2")).isEqualTo(1);
        assertThat(new UserTasteRepository(jdbc).find("u1").orElseThrow().recentSongIds()).containsExactly("s2", "s1");
    }

    @Test
    void anAppRetryWithTheSameEventIdCountsOnce() {
        PlayEvent first = play(0, "s1", 1.0);
        PlayEvent resent = PlayEvent.newBuilder(first).build(); // wahi meta.event_id, naya offset
        upload(0, first, resent);

        HourlyAggregator.Result r = aggregator.run();

        assertThat(r.newEvents()).isEqualTo(2);
        assertThat(r.plays()).isEqualTo(1);
        assertThat(streams("s1")).isEqualTo(1);
    }

    @Test
    void eventsForDeletedSongsAreDroppedButTheWatermarkMovesOn() {
        upload(0, play(0, "gone", 1.0), play(1, "s1", 0.1));

        HourlyAggregator.Result r = aggregator.run();

        assertThat(r.newEvents()).isEqualTo(2);
        assertThat(r.plays()).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT song_id FROM song_listen_daily", String.class)).containsExactly("s1");
        assertThat(streams("s1")).isZero(); // 10% = qualified stream nahi
        assertThat(jdbc.queryForObject("SELECT last_offset FROM lake_watermark", Long.class)).isEqualTo(1);
    }

    @Test
    void listingStartsADayBeforeTheOldestPartitionsLastFile() {
        List<String> seen = new ArrayList<>();
        store = new MemoryStore() {
            @Override public List<String> list(String prefix, String startAfter) {
                seen.add(startAfter);
                return super.list(prefix, startAfter);
            }
        };
        aggregator = new HourlyAggregator(store, () -> Map.of(),
                new ActivityTotals(jdbc, mock(RecombeeClient.class), mock(SearchClient.class), "songs"),
                new UserTasteRepository(jdbc), jdbc, new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource())), PREFIX, Clock.systemUTC());
        upload(0, play(0, "s1", 1.0));

        aggregator.run();
        aggregator.run();

        assertThat(seen).containsExactly(null, PREFIX + "/date=2026-12-16/");
    }
}
