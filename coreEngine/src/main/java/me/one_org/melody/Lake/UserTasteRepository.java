package me.one_org.melody.Lake;

import java.sql.Array;
import java.sql.Timestamp;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** user_taste table (V26) - JDBC se, chhoti si table hai. Timestamps UTC me. */
@Repository
public class UserTasteRepository {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<LinkedHashMap<String, Double>> WEIGHTS = new TypeReference<>() {};

    private final JdbcTemplate jdbc;

    public UserTasteRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UserTaste> find(String userId) {
        if (userId == null || userId.isBlank()) return Optional.empty();
        return jdbc.query("""
                SELECT genre_weights::text, recent_song_ids, seed_song_id, updated_at FROM user_taste WHERE user_id = ?
                """, rs -> {
            if (!rs.next()) return Optional.<UserTaste>empty();
            Array recent = rs.getArray(2);
            Timestamp updated = rs.getTimestamp(4);
            return Optional.of(new UserTaste(
                    JSON.readValue(rs.getString(1), WEIGHTS),
                    recent == null ? List.of() : Arrays.asList((String[]) recent.getArray()),
                    rs.getString(3),
                    updated == null ? null : updated.toLocalDateTime().toInstant(ZoneOffset.UTC)));
        }, userId);
    }

    /** Insert ya overwrite (hourly job ke transaction me). */
    public void save(String userId, UserTaste taste) {
        String weights = JSON.writeValueAsString(taste.genreWeights());
        jdbc.update(con -> {
            var ps = con.prepareStatement("""
                    INSERT INTO user_taste (user_id, genre_weights, recent_song_ids, seed_song_id, updated_at)
                    VALUES (?, ?::jsonb, ?, ?, ?)
                    ON CONFLICT (user_id) DO UPDATE SET genre_weights = EXCLUDED.genre_weights,
                      recent_song_ids = EXCLUDED.recent_song_ids, seed_song_id = EXCLUDED.seed_song_id,
                      updated_at = EXCLUDED.updated_at
                    """);
            ps.setString(1, userId);
            ps.setString(2, weights);
            ps.setArray(3, con.createArrayOf("text", taste.recentSongIds().toArray()));
            ps.setString(4, taste.seedSongId());
            ps.setTimestamp(5, Timestamp.valueOf(taste.updatedAt().atOffset(ZoneOffset.UTC).toLocalDateTime()));
            return ps;
        });
    }
}
