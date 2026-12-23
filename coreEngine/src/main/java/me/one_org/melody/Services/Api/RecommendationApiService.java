package me.one_org.melody.Services.Api;

import java.util.*;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Dto.Controllers.Api.RadioResponseDto;
import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Entity.Song;
import me.one_org.melody.Entity.User;
import me.one_org.melody.Enums.StatusEnum;
import me.one_org.melody.Recommendation.AudioProfile;
import me.one_org.melody.Recommendation.ExplorationBanditService;
import me.one_org.melody.Recommendation.Recombee;
import me.one_org.melody.Recommendation.RecommendationExperiment;
import me.one_org.melody.Recommendation.RecommendationFeedbackService;
import me.one_org.melody.Recommendation.RecommendationRankingEngine;
import me.one_org.melody.Recommendation.SessionTasteStore;
import me.one_org.melody.Recommendation.SessionTasteStore.SessionTaste;
import me.one_org.melody.Repository.SongsRepository;
import me.one_org.melody.Lake.UserTaste;
import me.one_org.melody.Lake.UserTasteRepository;
import me.one_org.melody.Repository.UsersRepository;

/**
 * Recommendations ka dimaag: similar songs, radio, session radio, aur "For you".
 *
 * Tareeka (radio): Recombee ke suggestions + database ke candidates (same genre/artist/album/language)
 * -> RecommendationRankingEngine se score aur variety -> agar kuch na bache to catalog fallback.
 * "For you": Recombee -> nahi to user ki history ka vibe -> naya user ho to onboarding genres.
 *
 * Service = asli business logic. Controller isko call karta hai, ye repositories (DB), cache aur
 * bahar ki services (Recombee, Algolia) ko use karta hai.
 * @Transactional(readOnly = true) = by default sirf padhne wale DB transactions (thode fast);
 * jo methods data badalte hain un pe alag se @Transactional laga hai.
 * @Cacheable = result Redis me cache hota hai (RedisConfig dekho).
 */
@Service
@Slf4j
@Transactional(readOnly = true)
public class RecommendationApiService {

    private final Recombee recombee;
    private final SongsRepository songsRepository;
    private final UserTasteRepository tastes;
    private final UsersRepository usersRepository;
    private final RecommendationRankingEngine rankingEngine;

    // Naye user ke chune hue genres (cold start)
    private final UserGenrePreferenceService genrePreferenceService;

    // Closed-loop impression & outcome logger (Phase 1)
    private final RecommendationFeedbackService feedbackService;

    // Live Redis session taste (Phase 2)
    private final SessionTasteStore sessionTasteStore;

    // A/B experiment bucketing & Thompson Sampling exploration slots (Phase 3)
    private final RecommendationExperiment experiment;
    private final ExplorationBanditService banditService;

    // Metrics counters (Micrometer): kitni recommendations kahan se aayin
    private final Counter recServCounter;
    private final Counter recFallbackCounter;
    private final Counter recColdStartCounter;

    @Autowired
    public RecommendationApiService(
            Recombee recombee,
            @Autowired(required = false) SongsRepository songsRepository,
            @Autowired(required = false) UserTasteRepository tastes,
            @Autowired(required = false) UsersRepository usersRepository,
            @Autowired(required = false) RecommendationRankingEngine rankingEngine,
            @Autowired(required = false) UserGenrePreferenceService genrePreferenceService,
            @Autowired(required = false) MeterRegistry meterRegistry,
            @Autowired(required = false) RecommendationFeedbackService feedbackService,
            @Autowired(required = false) SessionTasteStore sessionTasteStore,
            @Autowired(required = false) RecommendationExperiment experiment,
            @Autowired(required = false) ExplorationBanditService banditService) {
        this.recombee = recombee;
        this.songsRepository = songsRepository;
        this.tastes = tastes;
        this.usersRepository = usersRepository;
        this.rankingEngine = (rankingEngine != null) ? rankingEngine : new RecommendationRankingEngine();
        this.genrePreferenceService = genrePreferenceService;
        this.feedbackService = feedbackService;
        this.sessionTasteStore = sessionTasteStore;
        this.experiment = experiment;
        this.banditService = banditService;
        // Tests me MeterRegistry nahi hota - tab "kuch na karne wale" counters
        if (meterRegistry != null) {
            this.recServCounter    = meterRegistry.counter("recommendations.served",   "source", "recombee");
            this.recFallbackCounter= meterRegistry.counter("recommendations.served",   "source", "fallback");
            this.recColdStartCounter=meterRegistry.counter("recommendations.cold_start","source","genre_prefs");
        } else {
            io.micrometer.core.instrument.simple.SimpleMeterRegistry noOpReg =
                    new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
            this.recServCounter     = noOpReg.counter("recommendations.served",    "source", "recombee");
            this.recFallbackCounter = noOpReg.counter("recommendations.served",    "source", "fallback");
            this.recColdStartCounter= noOpReg.counter("recommendations.cold_start","source", "genre_prefs");
        }
    }

    /** Tests ke liye chhote constructors (kam dependencies ke saath). */
    public RecommendationApiService(Recombee recombee) {
        this(recombee, null, null, null, null, null, null, null, null, null, null);
    }

    public RecommendationApiService(Recombee recombee, SongsRepository songsRepository) {
        this(recombee, songsRepository, null, null, null, null, null, null, null, null, null);
    }

    public RecommendationApiService(
            Recombee recombee,
            SongsRepository songsRepository,
            UserTasteRepository tastes,
            UsersRepository usersRepository,
            RecommendationRankingEngine rankingEngine) {
        this(recombee, songsRepository, tastes, usersRepository, rankingEngine, null, null, null, null, null, null);
    }

    public RecommendationApiService(
            Recombee recombee,
            SongsRepository songsRepository,
            UserTasteRepository tastes,
            UsersRepository usersRepository,
            RecommendationRankingEngine rankingEngine,
            UserGenrePreferenceService genrePreferenceService,
            MeterRegistry meterRegistry) {
        this(recombee, songsRepository, tastes, usersRepository, rankingEngine, genrePreferenceService, meterRegistry, null, null, null, null);
    }

    public RecommendationApiService(
            Recombee recombee,
            SongsRepository songsRepository,
            UserTasteRepository tastes,
            UsersRepository usersRepository,
            RecommendationRankingEngine rankingEngine,
            UserGenrePreferenceService genrePreferenceService,
            MeterRegistry meterRegistry,
            RecommendationFeedbackService feedbackService) {
        this(recombee, songsRepository, tastes, usersRepository, rankingEngine,
                genrePreferenceService, meterRegistry, feedbackService, null, null, null);
    }

    public RecommendationApiService(
            Recombee recombee,
            SongsRepository songsRepository,
            UserTasteRepository tastes,
            UsersRepository usersRepository,
            RecommendationRankingEngine rankingEngine,
            UserGenrePreferenceService genrePreferenceService,
            MeterRegistry meterRegistry,
            RecommendationFeedbackService feedbackService,
            SessionTasteStore sessionTasteStore) {
        this(recombee, songsRepository, tastes, usersRepository, rankingEngine,
                genrePreferenceService, meterRegistry, feedbackService, sessionTasteStore, null, null);
    }

    /**
     * Right-panel "Similar songs": Recombee collaborative discovery + genre/language ranking
     * (Queue ko pehle best sound-first similar songs milte hain; excludeIds bhejne par queue wale gaane skip hote hain).
     */
    public List<SongDto> recommendSimilar(String songId, int count) {
        return recommendSimilar(songId, List.of(), count);
    }

    /** Is gaane se milte-julte discovery gaane (optional excludeIds ke saath - queue ke gaane skip karne ke liye). */
    public List<SongDto> recommendSimilar(String songId, List<String> excludeIds, int count) {
        return recommendSimilar(songId, null, excludeIds, count);
    }

    /** Phase 2 user-aware similar discovery (suppresses dislikes and live fast-skips). */
    public List<SongDto> recommendSimilar(String songId, String userId, List<String> excludeIds, int count) {
        Song seedSong = null;
        if (songsRepository != null && songId != null && !songId.isBlank()) {
            seedSong = songsRepository.findById(songId).orElse(null);
        }

        UserTaste taste = loadTaste(userId);
        SessionTaste session = loadSession(userId);
        List<String> safeExcludeList = excludeIds != null ? excludeIds : List.of();
        Set<String> excludes = buildExcludes(safeExcludeList, songId, taste, session, false);

        List<SongDto> recombeeHits = List.of();
        if (songId != null && !songId.isBlank()) {
            try {
                recombeeHits = userId != null && !userId.isBlank()
                        ? recombee.recommendRadioDetailed(songId, userId, RecommendationFeedbackService.SURFACE_SIMILAR_SONGS,
                                new ArrayList<>(excludes), Math.max(count * 3, 20))
                        : recombee.recommendRadioDetailed(songId, safeExcludeList, Math.max(count * 3, 20));
            } catch (Exception e) {
                log.warn("Recombee similar recommendation failed for seed {}: {}", songId, e.getMessage());
            }
        }

        List<Song> dbCandidates = getDatabaseCandidates(seedSong, songId);

        List<SongDto> discovery = rankingEngine.rankAndDiversifyLanguageFirst(
                seedSong,
                seedAudioProfile(seedSong),
                recombeeHits,
                dbCandidates,
                excludes,
                count
        );

        if (!discovery.isEmpty()) {
            logImpressions(userId, RecommendationFeedbackService.SURFACE_SIMILAR_SONGS,
                    RecommendationFeedbackService.ALGO_SIMILAR_DISCOVERY, null, songId, discovery, "hybrid");
            return discovery;
        }

        return fallbackCatalog(count);
    }

    /** Logs impressions asynchronously when feedbackService is wired (no-op in unit tests). */
    private void logImpressions(String userId, String surface, String algorithmVersion,
                                String recommId, String seedSongId, List<SongDto> songs, String source) {
        logImpressions(RecommendationFeedbackService.newRequestId(), userId, surface, algorithmVersion,
                recommId, seedSongId, songs, source);
    }

    private void logImpressions(String requestId, String userId, String surface, String algorithmVersion,
                                String recommId, String seedSongId, List<SongDto> songs, String source) {
        if (feedbackService != null && songs != null && !songs.isEmpty()) {
            feedbackService.recordImpressionsAsync(
                    requestId, userId, surface, algorithmVersion, recommId, seedSongId, songs, source);
        }
    }

    /**
     * Seed gaane se radio queue: Recombee + widened DB candidates ka single blended pool
     * -> MMR reranking + collaborator-aware artist cooldown (no back-to-back same artist!).
     */
    public List<SongDto> recommendRadio(String seedSongId, List<String> excludeIds, int count) {
        return recommendRadio(seedSongId, null, excludeIds, count);
    }

    /** Phase 2 user-aware radio queue with live Redis cooldown, skip suppression, and mood drift. */
    public List<SongDto> recommendRadio(String seedSongId, String userId, List<String> excludeIds, int count) {
        Song seedSong = null;
        if (songsRepository != null && seedSongId != null && !seedSongId.isBlank()) {
            seedSong = songsRepository.findById(seedSongId).orElse(null);
        }

        UserTaste taste = loadTaste(userId);
        SessionTaste session = loadSession(userId);
        List<String> safeExcludeList = excludeIds != null ? excludeIds : List.of();
        Set<String> excludes = buildExcludes(safeExcludeList, seedSongId, taste, session, true);
        Set<String> hardExcludes = buildExcludes(safeExcludeList, seedSongId, taste, session, false);

        // 1. Recombee collaborative hits + widened DB candidates into ONE pool
        List<SongDto> recombeeHits = List.of();
        if (seedSongId != null && !seedSongId.isBlank()) {
            try {
                recombeeHits = userId != null && !userId.isBlank()
                        ? recombee.recommendRadioDetailed(seedSongId, userId, RecommendationFeedbackService.SURFACE_RADIO_QUEUE,
                                new ArrayList<>(excludes), Math.max(count * 3, 25))
                        : recombee.recommendRadioDetailed(seedSongId, new ArrayList<>(excludes), Math.max(count * 3, 25));
            } catch (Exception e) {
                log.warn("Recombee radio recommendation failed for seed {}: {}", seedSongId, e.getMessage());
            }
        }
        List<Song> dbCandidates = getDatabaseCandidates(seedSong, seedSongId);
        AudioProfile seedAudio = blendWithSessionDrift(seedAudioProfile(seedSong), session);

        // 2. MMR + collaborator-aware cooldown (W=3, seed cap=1, artist cap=2, album cap=1)
        List<SongDto> queueSongs = rankingEngine.rankQueueWithMmr(
                seedSong, seedAudio, recombeeHits, dbCandidates, excludes, count, session, taste);
        // Tiny catalog safety: retry without soft recent-songs exclusion if queue came back empty
        if (queueSongs.isEmpty() && excludes.size() > hardExcludes.size()) {
            queueSongs = rankingEngine.rankQueueWithMmr(
                    seedSong, seedAudio, recombeeHits, dbCandidates, hardExcludes, count, session, taste);
        }

        if (!queueSongs.isEmpty()) {
            String variant = resolveRadioVariant(userId);
            if (isBanditVariant(variant)) {
                ExplorationBanditService.BanditInjection injected =
                        banditService.injectExploration(seedSong, queueSongs, dbCandidates, excludes, count);
                logImpressionsWithSources(RecommendationFeedbackService.newRequestId(), userId,
                        RecommendationFeedbackService.SURFACE_RADIO_QUEUE, variant, null, seedSongId,
                        injected.songs(), injected.sources(), RecommendationExperiment.SOURCE_MMR);
                return injected.songs();
            }
            logImpressions(userId, RecommendationFeedbackService.SURFACE_RADIO_QUEUE,
                    variant, null, seedSongId, queueSongs, RecommendationExperiment.SOURCE_MMR);
            return queueSongs;
        }

        // 3. Kuch bhi na mile to catalog ke active songs
        return fallbackCatalog(count);
    }

    /**
     * Session radio: blended Recombee session + widened DB pool -> MMR + artist cooldown
     * (recommId bhi lautata hai taaki agla batch pichle ke aage se aaye).
     */
    public RadioResponseDto recommendRadioSession(String seedSongId, List<String> excludeIds, int count) {
        return recommendRadioSession(seedSongId, null, excludeIds, count);
    }

    /** Phase 2 user-aware session radio (includes live cooldown, skip suppression, mood drift, and userId attribution). */
    public RadioResponseDto recommendRadioSession(String seedSongId, String userId, List<String> excludeIds, int count) {
        Song seedSong = null;
        if (songsRepository != null && seedSongId != null && !seedSongId.isBlank()) {
            seedSong = songsRepository.findById(seedSongId).orElse(null);
        }

        UserTaste taste = loadTaste(userId);
        SessionTaste session = loadSession(userId);
        List<String> safeExcludeList = excludeIds != null ? excludeIds : List.of();
        Set<String> excludes = buildExcludes(safeExcludeList, seedSongId, taste, session, true);
        Set<String> hardExcludes = buildExcludes(safeExcludeList, seedSongId, taste, session, false);

        RadioResponseDto recombeeResult = null;
        if (seedSongId != null && !seedSongId.isBlank()) {
            try {
                recombeeResult = userId != null && !userId.isBlank()
                        ? recombee.recommendRadioWithRecommId(seedSongId, userId, RecommendationFeedbackService.SURFACE_RADIO_QUEUE,
                                new ArrayList<>(excludes), Math.max(count * 3, 25))
                        : recombee.recommendRadioWithRecommId(seedSongId, new ArrayList<>(excludes), Math.max(count * 3, 25));
            } catch (Exception e) {
                log.warn("Recombee radio session failed for seed {}: {}", seedSongId, e.getMessage());
            }
        }

        List<SongDto> recombeeSongs = recombeeResult != null ? recombeeResult.songs() : List.of();
        String recommId = recombeeResult != null ? recombeeResult.recommId() : null;
        List<Song> dbCandidates = getDatabaseCandidates(seedSong, seedSongId);
        AudioProfile seedAudio = blendWithSessionDrift(seedAudioProfile(seedSong), session);

        List<SongDto> queueSongs = rankingEngine.rankQueueWithMmr(
                seedSong, seedAudio, recombeeSongs, dbCandidates, excludes, count, session, taste);
        if (queueSongs.isEmpty() && excludes.size() > hardExcludes.size()) {
            queueSongs = rankingEngine.rankQueueWithMmr(
                    seedSong, seedAudio, recombeeSongs, dbCandidates, hardExcludes, count, session, taste);
        }

        String requestId = RecommendationFeedbackService.newRequestId();
        if (!queueSongs.isEmpty()) {
            String variant = resolveRadioVariant(userId);
            if (isBanditVariant(variant)) {
                ExplorationBanditService.BanditInjection injected =
                        banditService.injectExploration(seedSong, queueSongs, dbCandidates, excludes, count);
                logImpressionsWithSources(requestId, userId, RecommendationFeedbackService.SURFACE_RADIO_QUEUE,
                        variant, recommId, seedSongId, injected.songs(), injected.sources(),
                        RecommendationExperiment.SOURCE_MMR);
                return new RadioResponseDto(injected.songs(), recommId, requestId);
            }
            logImpressions(requestId, userId, RecommendationFeedbackService.SURFACE_RADIO_QUEUE,
                    variant, recommId, seedSongId, queueSongs, RecommendationExperiment.SOURCE_MMR);
            return new RadioResponseDto(queueSongs, recommId, requestId);
        }
        return new RadioResponseDto(fallbackCatalog(count), null, requestId);
    }

    private String resolveRadioVariant(String userId) {
        return experiment != null ? experiment.radioVariant(userId) : RecommendationFeedbackService.ALGO_RADIO_MMR;
    }

    private boolean isBanditVariant(String variant) {
        return experiment != null && banditService != null && experiment.isBanditEnabled(variant);
    }

    private void logImpressionsWithSources(String requestId, String userId, String surface, String algorithmVersion,
                                           String recommId, String seedSongId, List<SongDto> songs,
                                           List<String> perItemSources, String defaultSource) {
        if (feedbackService != null && songs != null && !songs.isEmpty()) {
            feedbackService.recordImpressionsWithSourcesAsync(
                    requestId, userId, surface, algorithmVersion, recommId, seedSongId,
                    songs, perItemSources, defaultSource);
        }
    }

    private UserTaste loadTaste(String userId) {
        if (tastes == null || userId == null || userId.isBlank() || "anonymous".equalsIgnoreCase(userId.trim())) {
            return null;
        }
        try {
            return tastes.find(userId).orElse(null);
        } catch (Exception e) {
            log.debug("UserTaste lookup failed for {}: {}", userId, e.getMessage());
            return null;
        }
    }

    private SessionTaste loadSession(String userId) {
        if (sessionTasteStore == null || userId == null || userId.isBlank() || "anonymous".equalsIgnoreCase(userId.trim())) {
            return null;
        }
        return sessionTasteStore.get(userId);
    }

    private static Set<String> buildExcludes(List<String> baseExcludes, String seedSongId,
                                             UserTaste taste, SessionTaste session, boolean includeRecent) {
        Set<String> excludes = new HashSet<>();
        if (baseExcludes != null) excludes.addAll(baseExcludes);
        if (seedSongId != null && !seedSongId.isBlank()) excludes.add(seedSongId);
        if (taste != null) excludes.addAll(taste.dislikedSongSet());
        if (session != null) {
            if (session.skippedSongs() != null) excludes.addAll(session.skippedSongs());
            if (includeRecent && session.recentSongs() != null) excludes.addAll(session.recentSongs());
        }
        return excludes;
    }

    private static AudioProfile blendWithSessionDrift(AudioProfile seedAudio, SessionTaste session) {
        if (session == null || session.audioDrift() == null || !session.audioDrift().hasAny()) {
            return seedAudio;
        }
        if (seedAudio == null || !seedAudio.hasAny()) {
            return session.audioDrift();
        }
        return seedAudio.blend(session.audioDrift(), 0.30);
    }

    /**
     * Seed song ke audio features (energy, valence, tempo...).
     * Pehle song row me rakhe features use karte hain; row me na hon (purane songs) tabhi Recombee se maangte hain.
     * Kuch na mile to null. Genre se bane "nakli" seed (jinki id nahi) ka koi profile nahi hota.
     */
    AudioProfile seedAudioProfile(Song seedSong) {
        if (seedSong == null || seedSong.getId() == null) return null;
        AudioProfile stored = AudioProfile.of(seedSong);
        if (stored != null || recombee == null) return stored;
        return recombee.getAudioProfile(seedSong.getId());
    }

    /** Database se candidates: same genre (sabse zyada), language, artist(s), album, country, phir koi bhi. */
    private List<Song> getDatabaseCandidates(Song seedSong, String seedSongId) {
        List<Song> dbCandidates = new ArrayList<>();
        if (songsRepository != null && seedSong != null) {
            try {
                // Same genre ke gaane (wide vibe pool - sabse zyada)
                if (seedSong.getGenre() != null && !seedSong.getGenre().isBlank()) {
                    List<String> genreTokens = Arrays.stream(seedSong.getGenre().split(","))
                            .map(String::trim)
                            .filter(s -> !s.isBlank())
                            .distinct()
                            .toList();
                    if (genreTokens.size() <= 1) {
                        dbCandidates.addAll(songsRepository.findActiveByGenre(seedSong.getGenre().trim(), PageRequest.of(0, 50)));
                    } else {
                        int perGenre = Math.max(15, 50 / genreTokens.size());
                        for (String g : genreTokens) {
                            dbCandidates.addAll(songsRepository.findActiveByGenre(g, PageRequest.of(0, perGenre)));
                        }
                    }
                }
                // Same language ke gaane (wide pool so Tier 1 rarely spills into other languages)
                if (seedSong.getLanguage() != null && !seedSong.getLanguage().isBlank()) {
                    dbCandidates.addAll(songsRepository.findActiveByLanguage(seedSong.getLanguage().trim(), PageRequest.of(0, 100)));
                }
                // Same artist(s) ke gaane (sirf thode - taaki seed artist queue flood na kare)
                if (seedSong.getArtistName() != null && !seedSong.getArtistName().isBlank()) {
                    List<String> artistTokens = Arrays.stream(seedSong.getArtistName().split("[,/&]|\\b(?:ft|feat)(?:\\.|\\b)"))
                            .map(s -> s.replaceAll("^[.\\s]+|[.\\s]+$", "").trim())
                            .filter(s -> !s.isBlank())
                            .distinct()
                            .toList();
                    if (artistTokens.size() <= 1) {
                        dbCandidates.addAll(songsRepository.findActiveByArtistName(seedSong.getArtistName().trim(), PageRequest.of(0, 4)));
                    } else {
                        int perArtist = Math.max(2, 4 / artistTokens.size());
                        for (String a : artistTokens) {
                            dbCandidates.addAll(songsRepository.findActiveByArtistName(a, PageRequest.of(0, perArtist)));
                        }
                    }
                }
                // Same album ke max 3 gaane (shuffled - poora album flood na kare)
                if (seedSong.getAlbum() != null && !seedSong.getAlbum().isBlank()) {
                    List<Song> albumSongs = new ArrayList<>(songsRepository.findByAlbum(seedSong.getAlbum().trim()));
                    Collections.shuffle(albumSongs);
                    dbCandidates.addAll(albumSongs.subList(0, Math.min(3, albumSongs.size())));
                }
                // Same country ke gaane (local pasand)
                if (seedSong.getCountry() != null && !seedSong.getCountry().isBlank()) {
                    dbCandidates.addAll(songsRepository.findByCountry(seedSong.getCountry().trim(), PageRequest.of(0, 20)));
                }
                // Koi bhi active gaane
                dbCandidates.addAll(songsRepository.findActiveSongs(PageRequest.of(0, 25)));
                // Shuffle tie order so repeated radio sessions feel fresh
                Collections.shuffle(dbCandidates);
            } catch (Exception ex) {
                log.warn("Error gathering DB candidates for seed {}: {}", seedSongId, ex.getMessage());
            }
        }
        return dbCandidates;
    }

    /** "For you" list: Recombee -> history vibe -> onboarding genres -> catalog. Kaunsa source chala, metrics me ginte hain. */
    public List<SongDto> recommendForUser(String userId, int count) {
        if (userId == null || userId.isBlank() || "anonymous".equalsIgnoreCase(userId.trim())) {
            return fallbackCatalog(count);
        }

        // 1. Pehla source: Recombee ke is user ke liye personal suggestions
        List<SongDto> recombeeUserSongs = new ArrayList<>();
        try {
            Map<String, AudioProfile> recs = recombee.recommendForUserWithAudio(userId, Math.max(count * 3, 20));
            if (recs == null) {
                return recombeeUserSongs;
            }
            List<String> songIds = recs != null ? new ArrayList<>(recs.keySet()) : List.of();
            if (!songIds.isEmpty() && songsRepository != null) {
                Map<String, Song> songMap = songsRepository.findAllByIds(songIds).stream()
                        .filter(s -> s.getStatus() == null || s.getStatus() == StatusEnum.ACTIVE)
                        .collect(Collectors.toMap(Song::getId, Function.identity(), (a, b) -> a));

                for (String id : songIds) {
                    Song song = songMap.get(id);
                    if (song != null) {
                        // Song row ke audio features pehle; na hon to Recombee wale
                        SongDto dto = SongDto.fromEntity(song);
                        AudioProfile audio = recs.get(id);
                        if (audio != null && !dto.hasAudioFeatures()) {
                            dto = dto.withAudioFeatures(audio.tempo(), audio.energy(), audio.valence(), audio.danceability());
                        }
                        recombeeUserSongs.add(dto);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Recombee user recommendation failed for user {}: {}", userId, e.getMessage());
        }

        // 2. User ka "vibe" user_taste v2 + live Redis session se
        List<Song> dbCandidates = new ArrayList<>();
        Song vibeSeed = null;
        UserTaste taste = null;
        SessionTaste session = loadSession(userId);
        if (songsRepository != null) {
            try {
                taste = tastes != null ? tastes.find(userId).orElse(null) : null;
                List<String> topGenres = taste != null ? taste.topGenres(3) : List.of();
                if (topGenres.isEmpty()) {
                    // Cold start: abhi kuch suna nahi, onboarding me chune genres use karo
                    User user = usersRepository != null ? usersRepository.findById(userId).orElse(null) : null;
                    List<String> prefGenres = user != null && genrePreferenceService != null
                            ? genrePreferenceService.getPreferences(user)
                            : List.of();
                    if (!prefGenres.isEmpty()) {
                        // Sirf popularity nahi - chune genres se kitna milta hai, us hisaab se rank
                        vibeSeed = RecommendationRankingEngine.genreSeed(prefGenres);
                        int pg = Math.max(5, 20 / Math.max(1, prefGenres.size()));
                        for (String g : prefGenres) {
                            dbCandidates.addAll(songsRepository.findActiveByGenre(g, PageRequest.of(0, pg)));
                        }
                        recColdStartCounter.increment();
                        log.debug("[P6] Cold-start genre prefs used for user={}: {}", userId, prefGenres);
                    }
                } else {
                    // Sabse poora suna haal ka gaana = vibe seed (ranking engine iske sound ke paas wale upar rakhta hai)
                    if (taste != null &&taste.seedSongId() != null) {
                        vibeSeed = songsRepository.findById(taste.seedSongId()).orElse(null);
                    }
                    int fetchLimit = Math.max(5, 15 / topGenres.size());
                    for (String g : topGenres) {
                        dbCandidates.addAll(songsRepository.findActiveByGenre(g, PageRequest.of(0, fetchLimit)));
                    }
                }
            } catch (Exception ex) {
                log.warn("User taste recommendation failed for user {}: {}", userId, ex.getMessage());
            }
        }

        if (songsRepository != null) {
            dbCandidates.addAll(songsRepository.findActiveSongs(PageRequest.of(0, 20)));
        }

        // 3. Rank diverse pool (suppress dislikes + fast-skips, fall back to audio_centroid if seed lacks features)
        Set<String> feedExcludes = buildExcludes(List.of(), null, taste, session, false);
        AudioProfile feedAudio = seedAudioProfile(vibeSeed);
        if ((feedAudio == null || !feedAudio.hasAny()) && taste != null) {
            feedAudio = taste.centroidProfile();
        }
        int poolTarget = Math.max(count * 3, 24);
        Collections.shuffle(dbCandidates);
        List<SongDto> diverseUserFeed = rankingEngine.rankAndDiversify(
                vibeSeed,
                feedAudio,
                recombeeUserSongs,
                dbCandidates,
                feedExcludes,
                poolTarget
        );

        if (!diverseUserFeed.isEmpty()) {
            List<SongDto> personalized = rankingEngine.applyTasteAdjustments(diverseUserFeed, taste, session);
            recServCounter.increment();
            List<SongDto> finalFeed;
            if (personalized.size() > count) {
                // Keep top personalized tier (favorites / centroid match, non-skipped), shuffle inside it for freshness
                int topPoolSize = Math.min(personalized.size(), Math.max(count + 6, (int) Math.ceil(count * 1.5)));
                List<SongDto> rotated = new ArrayList<>(personalized.subList(0, topPoolSize));
                Collections.shuffle(rotated);
                finalFeed = rotated.subList(0, count);
            } else {
                finalFeed = personalized;
            }
            logImpressions(userId, RecommendationFeedbackService.SURFACE_MADE_FOR_YOU,
                    RecommendationFeedbackService.ALGO_FOR_YOU, null, null, finalFeed, "hybrid");
            return finalFeed;
        }

        recFallbackCounter.increment();
        return fallbackCatalog(count);
    }

    /** Kuch kaam na kare to bas catalog ke active songs. */
    private List<SongDto> fallbackCatalog(int count) {
        if (songsRepository != null) {
            try {
                return songsRepository.findActiveSongs(PageRequest.of(0, count))
                        .stream()
                        .map(SongDto::fromEntity)
                        .toList();
            } catch (Exception ex) {
                log.warn("Catalog fallback recommendation failed: {}", ex.getMessage());
            }
        }
        return List.of();
    }
}
