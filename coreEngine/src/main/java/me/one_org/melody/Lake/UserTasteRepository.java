package me.one_org.melody.Lake;

import java.sql.Array;
import java.sql.Timestamp;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** user_taste table (V26 + V30 v2 columns) - JDBC se. Timestamps UTC me. */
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
                SELECT genre_weights::text, recent_song_ids, seed_song_id, updated_at,
                       artist_weights::text, skipped_artists::text, disliked_song_ids, audio_centroid::text
                FROM user_taste WHERE user_id = ?
                """, rs -> {
            if (!rs.next()) return Optional.<UserTaste>empty();
            Array recent = rs.getArray(2);
            Timestamp updated = rs.getTimestamp(4);
            Array disliked = rs.getArray(7);
            return Optional.of(new UserTaste(
                    readMap(rs.getString(1)),
                    recent == null ? List.of() : Arrays.asList((String[]) recent.getArray()),
                    rs.getString(3),
                    updated == null ? null : updated.toLocalDateTime().toInstant(ZoneOffset.UTC),
                    readMap(rs.getString(5)),
                    readMap(rs.getString(6)),
                    disliked == null ? List.of() : Arrays.asList((String[]) disliked.getArray()),
                    readMap(rs.getString(8))));
        }, userId);
    }

    /** Insert ya overwrite (hourly job ke transaction me). */
    public void save(String userId, UserTaste taste) {
        String genreJson = JSON.writeValueAsString(safeMap(taste.genreWeights()));
        String artistJson = JSON.writeValueAsString(safeMap(taste.artistWeights()));
        String skippedJson = JSON.writeValueAsString(safeMap(taste.skippedArtists()));
        String centroidJson = JSON.writeValueAsString(safeMap(taste.audioCentroid()));
        List<String> recent = taste.recentSongIds() != null ? taste.recentSongIds() : List.of();
        List<String> disliked = taste.dislikedSongIds() != null ? taste.dislikedSongIds() : List.of();

        jdbc.update(con -> {
            var ps = con.prepareStatement("""
                    INSERT INTO user_taste (
                        user_id, genre_weights, recent_song_ids, seed_song_id, updated_at,
                        artist_weights, skipped_artists, disliked_song_ids, audio_centroid
                    )
                    VALUES (?, ?::jsonb, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?::jsonb)
                    ON CONFLICT (user_id) DO UPDATE SET
                        genre_weights     = EXCLUDED.genre_weights,
                        recent_song_ids   = EXCLUDED.recent_song_ids,
                        seed_song_id      = EXCLUDED.seed_song_id,
                        updated_at        = EXCLUDED.updated_at,
                        artist_weights    = EXCLUDED.artist_weights,
                        skipped_artists   = EXCLUDED.skipped_artists,
                        disliked_song_ids = EXCLUDED.disliked_song_ids,
                        audio_centroid    = EXCLUDED.audio_centroid
                    """);
            ps.setString(1, userId);
            ps.setString(2, genreJson);
            ps.setArray(3, con.createArrayOf("text", recent.toArray()));
            ps.setString(4, taste.seedSongId());
            ps.setTimestamp(5, Timestamp.valueOf(taste.updatedAt().atOffset(ZoneOffset.UTC).toLocalDateTime()));
            ps.setString(6, artistJson);
            ps.setString(7, skippedJson);
            ps.setArray(8, con.createArrayOf("text", disliked.toArray()));
            ps.setString(9, centroidJson);
            return ps;
        });
    }

    private static Map<String, Double> readMap(String raw) {
        if (raw == null || raw.isBlank()) return Map.of();
        return JSON.readValue(raw, WEIGHTS);
    }

    private static Map<String, Double> safeMap(Map<String, Double> map) {
        return map == null ? Map.of() : map;
    }
}
