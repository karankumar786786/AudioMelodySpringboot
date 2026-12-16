package me.one_org.melody.Activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.List;

import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.algolia.api.SearchClient;
import com.recombee.api_client.RecombeeClient;
import com.recombee.api_client.api_requests.Batch;

import me.oneorg.melody.events.EventIds;
import me.oneorg.melody.events.FavouriteChanged;
import me.oneorg.melody.events.ListenRange;
import me.oneorg.melody.events.SkipEvent;
import me.oneorg.melody.events.PlayEvent;
import me.oneorg.melody.events.Topics;

/**
 * Asli Postgres (saari Flyway migrations): activity consumer plays ko user_history me exactly once likhta hai,
 * qualified streams ginta hai, aur ek batch me Recombee + Algolia ko bhejta hai (dono mock).
 */
@Testcontainers(disabledWithoutDocker = true)
class ActivityConsumerIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");

    static JdbcTemplate jdbc;
    static TransactionTemplate tx;

    @BeforeAll
    static void migrate() {
        var ds = DataSourceBuilder.create().url(POSTGRES.getJdbcUrl())
                .username(POSTGRES.getUsername()).password(POSTGRES.getPassword()).build();
        Flyway.configure().dataSource(ds)
                .locations("filesystem:../migration/src/main/resources/db/migration")
                .load().migrate();
        jdbc = new JdbcTemplate(ds);
        tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        jdbc.update("INSERT INTO users (id, user_name, email) VALUES ('u-it', 'it', 'it@example.com') ON CONFLICT DO NOTHING");
        jdbc.update("""
                INSERT INTO songs (id, title, artist_name, duration, song_key, image_key, language, lrclib_id, status, job_id)
                VALUES ('s-it', 'Song', 'Artist', 200, 'k', 'i', 'en', 'l', 'ACTIVE', 'j')
                ON CONFLICT DO NOTHING
                """);
    }

    private static ConsumerRecord<String, SpecificRecord> record(SpecificRecord value) {
        return new ConsumerRecord<>(Topics.ACTIVITY, 0, 0, "u-it", value);
    }

    @Test
    @SuppressWarnings("unchecked")
    void writesHistoryOnceCountsQualifiedStreamsAndSyncsInOneBatch() throws Exception {
        RecombeeClient recombee = mock(RecombeeClient.class);
        SearchClient algolia = mock(SearchClient.class);
        ActivityConsumer consumer = new ActivityConsumer(jdbc, tx, recombee, algolia, "idx");

        Instant at = Instant.parse("2026-11-20T10:00:00Z");
        PlayEvent full = PlayEvent.newBuilder().setMeta(EventIds.meta(EventIds.newId(), at, at, "t"))
                .setUserId("u-it").setSongId("s-it").setListenedRatio(1.0).setDurationMs(200_000L)
                .setRanges(List.of(ListenRange.newBuilder().setStartMs(0).setEndMs(3_000).build()))
                .setQuality("320kbps").setPlatform("web").setStartupMs(400L).build();
        PlayEvent tooShort = PlayEvent.newBuilder().setMeta(EventIds.meta(EventIds.newId(), at, at, "t"))
                .setUserId("u-it").setSongId("s-it").setListenedRatio(0.05).setDurationMs(200_000L).build();
        PlayEvent unknownSong = PlayEvent.newBuilder().setMeta(EventIds.meta(EventIds.newId(), at, at, "t"))
                .setUserId("u-it").setSongId("missing").setListenedRatio(1.0).build();
        FavouriteChanged fav = FavouriteChanged.newBuilder().setMeta(EventIds.meta(EventIds.newId(), at, at, "t"))
                .setUserId("u-it").setSongId("s-it").setAdded(true).build();

        SkipEvent skip = SkipEvent.newBuilder().setMeta(EventIds.meta(EventIds.newId(), at, at, "t"))
                .setUserId("u-it").setSongId("s-it").setPositionMs(1_000L).build();

        consumer.onBatch(List.of(record(full), record(tooShort), record(unknownSong), record(fav), record(skip)));
        consumer.onBatch(List.of(record(full), record(skip)));   // dobara aaya (rebalance/replay)

        // History: 2 rows (missing song skip), qualified stream sirf 1, history count 2
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_history WHERE user_id = 'u-it'", Long.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT total_streams FROM song_metadata WHERE song_id = 's-it'", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT total_count FROM pagination_metadata WHERE entity_name = 'UserHistory_u-it'", Long.class)).isEqualTo(2);

        // Analytics: sirf naye plays (full + tooShort) aur ek skip - replay se kuch dobara nahi juda
        assertThat(jdbc.queryForObject("SELECT plays FROM song_listen_daily WHERE song_id = 's-it' AND day = DATE '2026-11-20'", Long.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT qualified_streams FROM song_listen_daily WHERE song_id = 's-it'", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT skips FROM song_listen_daily WHERE song_id = 's-it'", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT listens FROM song_timeline WHERE song_id = 's-it' AND sec = 2", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT startup_ms_sum FROM song_quality_daily WHERE song_id = 's-it' AND quality = '320kbps' AND platform = 'web'", Long.class)).isEqualTo(400);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM song_listen_daily WHERE song_id = 'missing'", Long.class)).isZero();

        // Recombee: pehle batch pe ek Batch call; replay pe dobara nahi (event id yaad hai)
        ArgumentCaptor<Batch> batch = ArgumentCaptor.forClass(Batch.class);
        verify(recombee, times(1)).send(batch.capture());
        // 3 play ratings + 1 skip rating + 1 favourite rating + 1 totalStreams update
        assertThat(batch.getValue().getRequests()).hasSize(6);

        // Algolia: song ke naye totalStreams
        ArgumentCaptor<List<java.util.Map<String, Object>>> updates = ArgumentCaptor.forClass(List.class);
        verify(algolia, times(1)).partialUpdateObjects(eq("idx"), updates.capture(), anyBoolean());
        assertThat(updates.getValue()).anySatisfy(u -> {
            assertThat(u.get("objectID")).isEqualTo("s-it");
            assertThat(u.get("totalStreams")).isEqualTo(1L);
        });
    }
}
