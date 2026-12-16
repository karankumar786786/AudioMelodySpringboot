package me.one_org.melody.Services.Api;

import java.time.Duration;
import java.time.LocalDateTime;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Dto.Controllers.Api.UpdateProgressRequestDto;
import me.one_org.melody.Dto.Controllers.Api.UserProgressDto;
import me.one_org.melody.Repository.SongsRepository;

/**
 * Playback progress (resume, "jahan chhoda tha"): har user ki sirf aakhri value, table user_progress (V22).
 * Pehle Redis me thi - ab Redis sirf cache hai, aur ye user ka data hai. App ise lagbhag har minute bhejta hai,
 * to ek chhota UPSERT. 30 din se purani progress "nahi hai" maani jaati hai.
 * Save / clear fail ho to sirf warning - playback kabhi nahi rukta.
 */
@Service
@Slf4j
public class UserProgressApiService {

    static final Duration PROGRESS_TTL = Duration.ofDays(30);

    private final JdbcClient jdbc;
    private final SongsRepository songsRepository;

    public UserProgressApiService(JdbcClient jdbc, SongsRepository songsRepository) {
        this.jdbc = jdbc;
        this.songsRepository = songsRepository;
    }

    /** Progress save karo (song, kitne second, kis playlist se). */
    public UserProgressDto saveProgress(String userId, UpdateProgressRequestDto request) {
        if (userId == null || userId.isBlank() || request == null) {
            return null;
        }
        double duration = request.duration() != null && request.duration() > 0 ? request.duration() : 0.0;
        double currentTime = Math.max(0.0, request.currentTime());
        double progressPercent = duration > 0 ? Math.min(100.0, (currentTime / duration) * 100.0) : 0.0;
        LocalDateTime now = LocalDateTime.now();
        try {
            jdbc.sql("""
                    INSERT INTO user_progress (user_id, song_id, current_time_sec, duration_sec, progress_percent,
                                               context_type, context_id, updated_at)
                    VALUES (:u, :s, :t, :d, :p, :ct, :ci, :now)
                    ON CONFLICT (user_id) DO UPDATE SET song_id = EXCLUDED.song_id, current_time_sec = EXCLUDED.current_time_sec,
                        duration_sec = EXCLUDED.duration_sec, progress_percent = EXCLUDED.progress_percent,
                        context_type = EXCLUDED.context_type, context_id = EXCLUDED.context_id, updated_at = EXCLUDED.updated_at
                    """)
                    .param("u", userId.trim()).param("s", request.songId()).param("t", currentTime).param("d", duration)
                    .param("p", progressPercent)
                    .param("ct", request.contextType() != null ? request.contextType() : "default")
                    .param("ci", request.contextId() != null ? request.contextId() : "")
                    .param("now", now).update();
        } catch (Exception e) {
            log.warn("Failed to save user progress for user [{}]: {}", userId, e.getMessage());
        }
        return new UserProgressDto(request.songId(), currentTime, duration, progressPercent,
                request.contextType(), request.contextId(), now, null);
    }

    /** Aakhri progress, song ki details ke saath. Kuch saved na ho to null; song delete ho gaya ho to song field null. */
    public UserProgressDto getProgress(String userId) {
        if (userId == null || userId.isBlank()) {
            return null;
        }
        try {
            return jdbc.sql("SELECT * FROM user_progress WHERE user_id = :u AND updated_at > :since")
                    .param("u", userId.trim()).param("since", LocalDateTime.now().minus(PROGRESS_TTL))
                    .query((rs, i) -> {
                        String songId = rs.getString("song_id");
                        SongDto song = songsRepository.findById(songId).map(SongDto::fromEntity).orElse(null);
                        return new UserProgressDto(songId, rs.getDouble("current_time_sec"), rs.getDouble("duration_sec"),
                                rs.getDouble("progress_percent"), rs.getString("context_type"), rs.getString("context_id"),
                                rs.getTimestamp("updated_at").toLocalDateTime(), song);
                    }).optional().orElse(null);
        } catch (Exception e) {
            log.warn("Failed to read user progress for user [{}]: {}", userId, e.getMessage());
            return null;
        }
    }

    /** Progress hatao. */
    public void clearProgress(String userId) {
        if (userId == null || userId.isBlank()) {
            return;
        }
        try {
            jdbc.sql("DELETE FROM user_progress WHERE user_id = :u").param("u", userId.trim()).update();
        } catch (Exception e) {
            log.warn("Failed to clear user progress for user [{}]: {}", userId, e.getMessage());
        }
    }
}
