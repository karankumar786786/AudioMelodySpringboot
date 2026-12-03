package me.oneorg.melody.streams.activity;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.extern.slf4j.Slf4j;
import me.oneorg.melody.events.PlayEvent;
import me.oneorg.melody.events.Topics;
import me.oneorg.melody.streams.config.QualifiedStream;

/**
 * activity profile ka Postgres sink: listening.play.v1 se user_history me likhta hai, event_id ke
 * hisaab se - dobara aaye to kuch insert nahi hota. Har naye "qualified" play pe usi transaction me
 * song ka total_streams aur user ka history count +1.
 */
@Component
@Profile("activity")
@Slf4j
public class ActivitySinks {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public ActivitySinks(JdbcTemplate jdbc, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.tx = tx;
    }

    /** Plays ko user_history me likho. */
    @KafkaListener(id = "activity-history-sink", topics = Topics.PLAY, containerFactory = "historySinkFactory")
    public void history(List<ConsumerRecord<String, PlayEvent>> records) {
        tx.executeWithoutResult(status -> writeHistory(records.stream().map(ConsumerRecord::value).filter(v -> v != null).toList()));
    }

    /** Ek transaction me: history rows insert (event_id pe duplicate skip), naye qualified plays pe streams +1, history count +1. */
    void writeHistory(List<PlayEvent> plays) {
        Map<String, Long> streamsBySong = new HashMap<>();
        Map<String, Long> historyByUser = new HashMap<>();
        for (PlayEvent e : plays) {
            double ratio = Math.max(0.0, Math.min(1.0, e.getListenedRatio()));
            int inserted = jdbc.update("""
                    INSERT INTO user_history (id, user_id, song_id, part, listened_at)
                    SELECT ?, ?, ?, ?, ?
                     WHERE EXISTS (SELECT 1 FROM users WHERE id = ?) AND EXISTS (SELECT 1 FROM songs WHERE id = ?)
                    ON CONFLICT (id) DO NOTHING
                    """, e.getMeta().getEventId(), e.getUserId(), e.getSongId(), (int) (ratio * 100),
                    Timestamp.from(e.getMeta().getOccurredAt()), e.getUserId(), e.getSongId());
            if (inserted == 0) continue;
            historyByUser.merge(e.getUserId(), 1L, Long::sum);
            if (QualifiedStream.qualifies(ratio, e.getDurationMs())) {
                streamsBySong.merge(e.getSongId(), 1L, Long::sum);
            }
        }
        streamsBySong.forEach((songId, n) -> {
            int updated = jdbc.update("UPDATE song_metadata SET total_streams = total_streams + ?, updated_at = now() WHERE song_id = ?", n, songId);
            if (updated == 0) {
                jdbc.update("""
                        INSERT INTO song_metadata (id, song_id, total_streams) VALUES (gen_random_uuid()::text, ?, ?)
                        ON CONFLICT (song_id) DO UPDATE SET total_streams = song_metadata.total_streams + EXCLUDED.total_streams
                        """, songId, n);
            }
        });
        historyByUser.forEach((userId, n) -> {
            String entity = "UserHistory_" + userId;
            jdbc.update("""
                    INSERT INTO pagination_metadata (id, entity_name, total_count, active_count, blocked_count, deleted_count)
                    VALUES (gen_random_uuid()::text, ?, ?, ?, 0, 0)
                    ON CONFLICT (entity_name) DO UPDATE SET total_count = pagination_metadata.total_count + EXCLUDED.total_count,
                      active_count = pagination_metadata.active_count + EXCLUDED.active_count
                    """, entity, n, n);
        });
        if (!historyByUser.isEmpty()) {
            log.debug("user_history: {} new plays, {} songs counted", historyByUser.values().stream().mapToLong(Long::longValue).sum(), streamsBySong.size());
        }
    }
}
