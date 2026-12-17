package me.one_org.melody.Services.Api;

import java.time.Duration;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Dto.Controllers.Api.UpdateProgressRequestDto;
import me.one_org.melody.Dto.Controllers.Api.UserProgressDto;
import me.one_org.melody.Repository.SongsRepository;
import me.one_org.melody.Services.General.StateKv;

/**
 * Playback progress (resume, "jahan chhoda tha"): har user ki sirf aakhri value, Redis key "state:progress:{userId}",
 * TTL 30 din (har save pe phir se 30 din). App ise lagbhag har minute bhejta hai - Postgres me har minute ka UPSERT
 * bekaar tha, ye thodi der wali state hai. Save / clear / read fail ho to sirf warning - playback kabhi nahi rukta.
 */
@Service
@Slf4j
public class UserProgressApiService {

    static final Duration PROGRESS_TTL = Duration.ofDays(30);

    /** Redis me jo rakha jaata hai (song ki details nahi - wo padhte waqt DB se). */
    record Saved(String songId, double currentTime, double duration, double progressPercent, String contextType,
                 String contextId, LocalDateTime updatedAt) {}

    private final StateKv kv;
    private final SongsRepository songsRepository;

    public UserProgressApiService(StateKv kv, SongsRepository songsRepository) {
        this.kv = kv;
        this.songsRepository = songsRepository;
    }

    private static String key(String userId) {
        return "progress:" + userId.trim();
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
            kv.put(key(userId), new Saved(request.songId(), currentTime, duration, progressPercent,
                    request.contextType() != null ? request.contextType() : "default",
                    request.contextId() != null ? request.contextId() : "", now), PROGRESS_TTL);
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
            return kv.get(key(userId), Saved.class).map(p -> {
                SongDto song = songsRepository.findById(p.songId()).map(SongDto::fromEntity).orElse(null);
                return new UserProgressDto(p.songId(), p.currentTime(), p.duration(), p.progressPercent(),
                        p.contextType(), p.contextId(), p.updatedAt(), song);
            }).orElse(null);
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
            kv.delete(key(userId));
        } catch (Exception e) {
            log.warn("Failed to clear user progress for user [{}]: {}", userId, e.getMessage());
        }
    }
}
