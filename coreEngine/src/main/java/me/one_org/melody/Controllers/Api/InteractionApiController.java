package me.one_org.melody.Controllers.Api;

import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import me.one_org.melody.Dto.Controllers.Api.InteractionBatchRequestDto;
import me.one_org.melody.Dto.Controllers.Api.PaginationMetaDataDto;
import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Dto.Controllers.Api.TrackPlayRequestDto;
import me.one_org.melody.Dto.Controllers.Api.TrackSearchClickRequestDto;
import me.one_org.melody.Dto.Controllers.Api.TrackSearchPlayRequestDto;
import me.one_org.melody.Dto.Controllers.Api.TrackSkipRequestDto;
import me.one_org.melody.Dto.Controllers.PaginatedResponseDto;
import me.one_org.melody.Events.Kafka.ListenDetail;
import me.one_org.melody.Events.Kafka.TelemetryProducer;
import me.one_org.melody.Events.Kafka.TelemetryRateLimiter;
import me.one_org.melody.Exceptions.UnauthorizedException;
import me.one_org.melody.Security.CurrentUser;
import me.one_org.melody.Security.CustomUserDetails;
import me.one_org.melody.Services.Api.InteractionApiService;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import me.one_org.melody.Recommendation.AudioProfile;
import me.one_org.melody.Recommendation.SessionTasteStore;
import me.one_org.melody.Repository.SongsRepository;
import me.oneorg.melody.events.FeedbackAction;
import me.oneorg.melody.events.QueueAction;
import me.oneorg.melody.events.SearchAction;

/**
 * User ki activity (telemetry) aur favourites ki API: /api/interaction/...
 * App har play, skip, search click, queue change, dislike, share yahan bhejta hai.
 * Har event Kafka pe jaata hai aur jawab 202 Accepted ("le liya, baad me process hoga");
 * Kafka event na le paaye to 503 (app event rakh ke baad me retry karta hai).
 * Har user ki rate limit lagti hai (TelemetryRateLimiter).
 *
 * Controller = HTTP request ka pehla stop. Ye sirf request padhta hai, service ko kaam deta hai,
 * aur response (JSON) lautata hai. Asli logic service me hai.
 */
@RestController
@RequestMapping("/api/interaction")
@Validated
public class InteractionApiController {

    private final InteractionApiService interactionAppService;
    private final TelemetryProducer telemetry;
    private final TelemetryRateLimiter rateLimiter;
    private final SessionTasteStore sessionTasteStore;
    private final SongsRepository songsRepository;
    private final Executor sessionExecutor;

    @Autowired
    public InteractionApiController(InteractionApiService interactionAppService,
                                    TelemetryProducer telemetry,
                                    TelemetryRateLimiter rateLimiter,
                                    @Autowired(required = false) SessionTasteStore sessionTasteStore,
                                    @Autowired(required = false) SongsRepository songsRepository) {
        this(interactionAppService, telemetry, rateLimiter, sessionTasteStore, songsRepository,
                Executors.newVirtualThreadPerTaskExecutor());
    }

    /** Backward-compatible 3-arg constructor (unit tests without live session store). */
    public InteractionApiController(InteractionApiService interactionAppService,
                                    TelemetryProducer telemetry,
                                    TelemetryRateLimiter rateLimiter) {
        this(interactionAppService, telemetry, rateLimiter, null, null, Runnable::run);
    }

    /** Constructor allowing a deterministic executor in unit tests. */
    public InteractionApiController(InteractionApiService interactionAppService,
                                    TelemetryProducer telemetry,
                                    TelemetryRateLimiter rateLimiter,
                                    SessionTasteStore sessionTasteStore,
                                    SongsRepository songsRepository,
                                    Executor sessionExecutor) {
        this.interactionAppService = interactionAppService;
        this.telemetry = telemetry;
        this.rateLimiter = rateLimiter;
        this.sessionTasteStore = sessionTasteStore;
        this.songsRepository = songsRepository;
        this.sessionExecutor = sessionExecutor != null ? sessionExecutor : Runnable::run;
    }

    // ── Telemetry endpoints: event Kafka pe, jawab 202 Accepted ──

    /** POST /api/interaction/play - ek gaana suna (kitna %, aur optional listening detail). */
    @PostMapping("/play")
    public ResponseEntity<Void> trackPlay(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @RequestBody TrackPlayRequestDto data) {
        String userId = requireUser(currentUser);
        rateLimiter.consume(userId, 1);
        ListenDetail detail = ListenDetail.of(data.ranges(), data.exitMs(), data.skipped(), data.seeks(),
                data.quality(), data.platform(), data.startupMs(), data.rebufferCount(), data.rebufferMs(),
                data.durationMs());
        telemetry.play(userId, data.songId(), data.percentage(), data.durationMs(), detail);
        recordSessionPlay(userId, data.songId(), data.percentage());
        return done();
    }

    /** POST /api/interaction/skip - gaana skip kiya. */
    @PostMapping("/skip")
    public ResponseEntity<Void> trackSkip(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @RequestBody TrackSkipRequestDto data) {
        String userId = requireUser(currentUser);
        rateLimiter.consume(userId, 1);
        telemetry.skip(userId, data.songId(), data.positionMs());
        recordSessionSkip(userId, data.songId(), data.positionMs());
        return done();
    }

    /** POST /api/interaction/search-play - search result se gaana chalaya. */
    @PostMapping("/search-play")
    public ResponseEntity<Void> trackSearchPlay(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @RequestBody TrackSearchPlayRequestDto data) {
        String userId = currentUser != null ? currentUser.getId() : null;
        rateLimiter.consume(rateKey(userId), 1);
        telemetry.search(userId, SearchAction.PLAY, "SONG", data.songId());
        return done();
    }

    /** POST /api/interaction/search-click - search result pe click kiya. */
    @PostMapping("/search-click")
    public ResponseEntity<Void> trackSearchClick(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @RequestBody TrackSearchClickRequestDto data) {
        String userId = currentUser != null ? currentUser.getId() : null;
        rateLimiter.consume(rateKey(userId), 1);
        String type = data.type() == null || data.type().isBlank() ? "SONG" : data.type().trim().toUpperCase();
        telemetry.search(userId, SearchAction.CLICK, type, data.id());
        return done();
    }

    /** POST /api/interaction/queue-add - queue me gaana joda. */
    @PostMapping("/queue-add")
    public ResponseEntity<Void> trackQueueAdd(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @RequestBody TrackSearchPlayRequestDto data) {
        if (currentUser != null) {
            rateLimiter.consume(currentUser.getId(), 1);
            telemetry.queue(currentUser.getId(), data.songId(), QueueAction.ADD);
        }
        return done();
    }

    /** POST /api/interaction/queue-remove - queue se gaana hataya. */
    @PostMapping("/queue-remove")
    public ResponseEntity<Void> trackQueueRemove(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @RequestBody TrackSearchPlayRequestDto data) {
        if (currentUser != null) {
            rateLimiter.consume(currentUser.getId(), 1);
            telemetry.queue(currentUser.getId(), data.songId(), QueueAction.REMOVE);
        }
        return done();
    }

    /** POST /api/interaction/dislike - gaana pasand nahi aaya. */
    @PostMapping("/dislike")
    public ResponseEntity<Void> trackDislike(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @RequestBody TrackSkipRequestDto data) {
        if (currentUser != null) {
            rateLimiter.consume(currentUser.getId(), 1);
            telemetry.feedback(currentUser.getId(), data.songId(), FeedbackAction.DISLIKE);
            recordSessionDislike(currentUser.getId(), data.songId());
        }
        return done();
    }

    /** POST /api/interaction/share - gaana share kiya. */
    @PostMapping("/share")
    public ResponseEntity<Void> trackShare(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @RequestBody TrackSkipRequestDto data) {
        if (currentUser != null) {
            rateLimiter.consume(currentUser.getId(), 1);
            telemetry.feedback(currentUser.getId(), data.songId(), FeedbackAction.SHARE);
        }
        return done();
    }

    /**
     * POST /api/interaction/batch - app ki queue se ek call me 50 tak events.
     */
    @PostMapping("/batch")
    public ResponseEntity<Map<String, Integer>> trackBatch(
            @CurrentUser CustomUserDetails currentUser,
            @Valid @RequestBody InteractionBatchRequestDto data) {
        String userId = requireUser(currentUser);
        rateLimiter.consume(userId, data.events().size());
        int accepted = telemetry.batch(userId, data.events());
        recordSessionBatch(userId, data.events());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("accepted", accepted));
    }

    private void recordSessionPlay(String userId, String songId, double ratio) {
        if (sessionTasteStore == null || songsRepository == null || songId == null || songId.isBlank()) return;
        sessionExecutor.execute(() -> {
            songsRepository.findById(songId).ifPresent(song ->
                    sessionTasteStore.recordPlay(userId, songId, song.getArtistName(), ratio, AudioProfile.of(song)));
        });
    }

    private void recordSessionSkip(String userId, String songId, Long positionMs) {
        if (sessionTasteStore == null || songsRepository == null || songId == null || songId.isBlank()) return;
        sessionExecutor.execute(() -> {
            songsRepository.findById(songId).ifPresent(song ->
                    sessionTasteStore.recordSkip(userId, songId, song.getArtistName(), positionMs));
        });
    }

    private void recordSessionDislike(String userId, String songId) {
        if (sessionTasteStore == null || songsRepository == null || songId == null || songId.isBlank()) return;
        sessionExecutor.execute(() -> {
            songsRepository.findById(songId).ifPresent(song ->
                    sessionTasteStore.recordDislike(userId, songId, song.getArtistName()));
        });
    }

    private void recordSessionBatch(String userId, List<InteractionBatchRequestDto.Event> events) {
        if (sessionTasteStore == null || songsRepository == null || events == null || events.isEmpty()) return;
        for (InteractionBatchRequestDto.Event ev : events) {
            if (ev == null || ev.type() == null || ev.songId() == null || ev.songId().isBlank()) continue;
            switch (ev.type().trim().toLowerCase()) {
                case "play" -> recordSessionPlay(userId, ev.songId(), ev.percentage() != null ? ev.percentage() : 0.0);
                case "skip" -> recordSessionSkip(userId, ev.songId(), ev.positionMs());
                case "dislike" -> recordSessionDislike(userId, ev.songId());
                default -> { }
            }
        }
    }

    /** Telemetry ka jawab: 202 Accepted. */
    private static ResponseEntity<Void> done() {
        return ResponseEntity.accepted().build();
    }

    /** Login zaroori hai - nahi to 401. User ki id lautata hai. */
    private static String requireUser(CustomUserDetails currentUser) {
        if (currentUser == null) throw new UnauthorizedException("Login required");
        return currentUser.getId();
    }

    /** Rate limit ki key: user id, ya login na ho to "anonymous". */
    private static String rateKey(String userId) {
        return userId != null ? userId : TelemetryProducer.ANONYMOUS;
    }

    /** POST /api/interaction/favourite/{songId} - favourite me jodo. */
    @PostMapping("/favourite/{songId}")
    public ResponseEntity<Void> addFavourite(
            @CurrentUser CustomUserDetails currentUser,
            @PathVariable @NotBlank(message = "Song ID is required") String songId) {
        interactionAppService.addFavourite(currentUser.getId(), songId);
        return ResponseEntity.ok().build();
    }

    /** DELETE /api/interaction/favourite/{songId} - favourite se hatao (204). */
    @DeleteMapping("/favourite/{songId}")
    public ResponseEntity<Void> removeFavourite(
            @CurrentUser CustomUserDetails currentUser,
            @PathVariable @NotBlank(message = "Song ID is required") String songId) {
        interactionAppService.removeFavourite(currentUser.getId(), songId);
        return ResponseEntity.noContent().build();
    }

    /** GET /api/interaction/favourites - user ke favourite songs, page by page. */
    @GetMapping("/favourites")
    public ResponseEntity<PaginatedResponseDto<SongDto>> getFavourites(
            @CurrentUser CustomUserDetails currentUser,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        List<SongDto> favourites = interactionAppService.getFavouritesPaginated(currentUser.getId(), page, size);
        PaginationMetaDataDto metaData = interactionAppService.getFavouritesPaginationMetaData(currentUser.getId());
        return ResponseEntity.ok(new PaginatedResponseDto<>(favourites, page, size, metaData));
    }
}
