package me.one_org.melody.Services.Api;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import me.one_org.melody.Dto.Controllers.Api.ArtistDto;
import me.one_org.melody.Dto.Controllers.Api.PaginationMetaDataDto;
import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Dto.Controllers.PaginatedResponseDto;
import me.one_org.melody.Entity.Song;
import me.one_org.melody.Recommendation.AudioProfile;
import me.one_org.melody.Recommendation.RecommendationRankingEngine;
import me.one_org.melody.Repository.SongsRepository;

/**
 * Music videos ka logic: browse (latest/popular/trending), trending, popular, related, artist ke videos.
 *
 * Service = asli business logic. Controller isko call karta hai, ye repositories (DB), cache aur
 * bahar ki services (Recombee, Algolia) ko use karta hai.
 * @Transactional(readOnly = true) = by default sirf padhne wale DB transactions (thode fast);
 * jo methods data badalte hain un pe alag se @Transactional laga hai.
 * @Cacheable = result Redis me cache hota hai (RedisConfig dekho).
 */
@Service
@Transactional(readOnly = true)
public class VideosApiService {

    private final SongsRepository songsRepository;
    private final ArtistApiService artistApiService;
    private final UserGenrePreferenceService userGenrePreferenceService;
    private final RecommendationRankingEngine rankingEngine;

    public VideosApiService(SongsRepository songsRepository,
                            ArtistApiService artistApiService,
                            UserGenrePreferenceService userGenrePreferenceService,
                            RecommendationRankingEngine rankingEngine) {
        this.songsRepository = songsRepository;
        this.artistApiService = artistApiService;
        this.userGenrePreferenceService = userGenrePreferenceService;
        this.rankingEngine = rankingEngine;
    }

    /** Videos page by page; sort = latest / popular / trending; genre, language optional. */
    public PaginatedResponseDto<SongDto> getVideos(int page, int size, String genre, String language, String sort) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(50, size));
        String cleanGenre = (genre != null && !genre.trim().isBlank() && !genre.trim().equalsIgnoreCase("all"))
                ? genre.trim() : null;
        String cleanLanguage = (language != null && !language.trim().isBlank() && !language.trim().equalsIgnoreCase("all"))
                ? language.trim() : null;
        String effectiveSort = (sort != null && !sort.trim().isBlank()) ? sort.trim().toLowerCase() : "latest";

        List<Song> songs;
        if ("popular".equals(effectiveSort)) {
            songs = songsRepository.findVideosPopular(cleanGenre, cleanLanguage, PageRequest.of(safePage, safeSize));
        } else if ("trending".equals(effectiveSort)) {
            // Trending sirf top list deta hai: page 0 pe trending, aage ke pages pe popular
            if (safePage == 0) {
                songs = songsRepository.findTrendingVideos(safeSize, "7d", cleanGenre, cleanLanguage);
            } else {
                songs = songsRepository.findVideosPopular(cleanGenre, cleanLanguage, PageRequest.of(safePage, safeSize));
            }
        } else {
            songs = songsRepository.findVideosLatest(cleanGenre, cleanLanguage, PageRequest.of(safePage, safeSize));
        }

        long totalCount = songsRepository.countVideos(cleanGenre, cleanLanguage);
        PaginationMetaDataDto meta = new PaginationMetaDataDto(
                "videos",
                "songs",
                totalCount,
                totalCount,
                0L,
                0L,
                LocalDateTime.now()
        );

        List<SongDto> dtos = songs.stream()
                .map(SongDto::fromEntity)
                .toList();

        return new PaginatedResponseDto<>(dtos, safePage, safeSize, meta);
    }

    /** Trending videos (cache me). */
    @Cacheable(
        value = "trending_videos",
        key = "#limit + '_' + (#window != null ? #window : '7d') + '_' + (#genre != null ? #genre : 'all') + '_' + (#language != null ? #language : 'all')"
    )
    public List<SongDto> getTrendingVideos(int limit, String window, String genre, String language) {
        int safeLimit = Math.max(1, Math.min(50, limit));
        String cleanGenre = (genre != null && !genre.trim().isBlank() && !genre.trim().equalsIgnoreCase("all"))
                ? genre.trim() : null;
        String cleanLanguage = (language != null && !language.trim().isBlank() && !language.trim().equalsIgnoreCase("all"))
                ? language.trim() : null;

        return songsRepository.findTrendingVideos(safeLimit, window, cleanGenre, cleanLanguage).stream()
                .map(SongDto::fromEntity)
                .toList();
    }

    /** Popular videos (cache me). */
    @Cacheable(
        value = "popular_videos",
        key = "#limit + '_' + (#genre != null ? #genre : 'all') + '_' + (#language != null ? #language : 'all')"
    )
    public List<SongDto> getPopularVideos(int limit, String genre, String language) {
        int safeLimit = Math.max(1, Math.min(50, limit));
        String cleanGenre = (genre != null && !genre.trim().isBlank() && !genre.trim().equalsIgnoreCase("all"))
                ? genre.trim() : null;
        String cleanLanguage = (language != null && !language.trim().isBlank() && !language.trim().equalsIgnoreCase("all"))
                ? language.trim() : null;

        return songsRepository.findVideosPopular(cleanGenre, cleanLanguage, PageRequest.of(0, safeLimit)).stream()
                .map(SongDto::fromEntity)
                .toList();
    }

    /** Related videos (cache me, max 30). Video na mile to bhi popular videos aa jaate hain. */
    @Cacheable(value = "related_videos", key = "#songId + '_' + #limit")
    public List<SongDto> getRelatedVideos(String songId, int limit) {
        int safeLimit = Math.max(1, Math.min(30, limit));
        Song currentSong = songsRepository.findById(songId)
                .orElse(null);

        String artistName = currentSong != null ? currentSong.getArtistName() : null;
        String genre = currentSong != null ? currentSong.getGenre() : null;

        return songsRepository.findRelatedVideos(songId, artistName, genre, safeLimit).stream()
                .map(SongDto::fromEntity)
                .toList();
    }

    /** Home page "Videos you love": har request pe tier ke andar shuffle taaki fresh & personalized videos milein (max 2 per artist). */
    public List<SongDto> getVideosForYou(String userId, int limit) {
        int safeLimit = Math.max(1, Math.min(30, limit));
        List<Song> pool = new ArrayList<>(songsRepository.findVideosPopular(null, null, PageRequest.of(0, 100)));
        if (pool.isEmpty()) {
            return List.of();
        }

        List<SongDto> selected = new ArrayList<>(safeLimit);
        Set<String> seenIds = new HashSet<>();
        Map<String, Integer> artistCounts = new HashMap<>();

        if (userId != null && !userId.isBlank()) {
            // 1. Followed artists ke videos (tier ke andar shuffle)
            List<String> followedNames = artistApiService.getFollowedArtists(userId).stream()
                    .map(ArtistDto::name)
                    .filter(n -> n != null && !n.isBlank())
                    .map(n -> n.trim().toLowerCase(Locale.ROOT))
                    .toList();
            if (!followedNames.isEmpty()) {
                List<Song> artistVideos = new ArrayList<>();
                for (Song s : pool) {
                    String artist = s.getArtistName() != null ? s.getArtistName().toLowerCase(Locale.ROOT) : "";
                    if (followedNames.stream().anyMatch(artist::contains)) {
                        artistVideos.add(s);
                    }
                }
                Collections.shuffle(artistVideos);
                for (Song s : artistVideos) {
                    if (selected.size() >= safeLimit) break;
                    tryAddDiverseVideo(s, selected, seenIds, artistCounts, 2);
                }
            }

            // 2. Onboarding preferred genres ke videos (tier ke andar shuffle)
            if (selected.size() < safeLimit) {
                List<String> genres = userGenrePreferenceService.getPreferences(userId).stream()
                        .filter(g -> g != null && !g.isBlank())
                        .map(g -> g.trim().toLowerCase(Locale.ROOT))
                        .toList();
                if (!genres.isEmpty()) {
                    List<Song> genreVideos = new ArrayList<>();
                    for (Song s : pool) {
                        String genre = s.getGenre() != null ? s.getGenre().toLowerCase(Locale.ROOT) : "";
                        if (genres.stream().anyMatch(genre::contains)) {
                            genreVideos.add(s);
                        }
                    }
                    Collections.shuffle(genreVideos);
                    for (Song s : genreVideos) {
                        if (selected.size() >= safeLimit) break;
                        tryAddDiverseVideo(s, selected, seenIds, artistCounts, 2);
                    }
                }
            }
        }

        // 3. Remaining slots with shuffled diverse popular videos
        Collections.shuffle(pool);
        for (Song s : pool) {
            if (selected.size() >= safeLimit) break;
            tryAddDiverseVideo(s, selected, seenIds, artistCounts, 2);
        }

        // 4. Fill any remaining slots relaxing artist limit
        if (selected.size() < safeLimit) {
            for (Song s : pool) {
                if (selected.size() >= safeLimit) break;
                if (s.getId() != null && seenIds.add(s.getId())) {
                    selected.add(SongDto.fromEntity(s));
                }
            }
        }

        return selected;
    }

    /** Right panel "Similar Videos": sound-first + artist/album/genre affinity over music videos only. */
    public List<SongDto> getSimilarVideos(String songId, List<String> excludeIds, int limit) {
        int safeLimit = Math.max(1, Math.min(30, limit));
        Song seedSong = (songId != null && !songId.isBlank())
                ? songsRepository.findById(songId).orElse(null)
                : null;

        if (seedSong == null) {
            return getVideosForYou(null, safeLimit);
        }

        Map<String, Song> candidateMap = new LinkedHashMap<>();
        for (Song s : songsRepository.findRelatedVideos(songId, seedSong.getArtistName(), seedSong.getGenre(), 30)) {
            if (s.getId() != null) candidateMap.putIfAbsent(s.getId(), s);
        }
        for (Song s : songsRepository.findVideosPopular(null, null, PageRequest.of(0, 60))) {
            if (s.getId() != null) candidateMap.putIfAbsent(s.getId(), s);
        }

        Set<String> excludes = new HashSet<>();
        if (excludeIds != null) {
            excludes.addAll(excludeIds);
        }
        excludes.add(songId);

        List<SongDto> ranked = rankingEngine.rankSimilarSongs(
                seedSong,
                AudioProfile.of(seedSong),
                new ArrayList<>(candidateMap.values()),
                excludes,
                safeLimit
        );

        return !ranked.isEmpty() ? ranked : getRelatedVideos(songId, safeLimit);
    }

    private boolean tryAddDiverseVideo(Song s,
                                       List<SongDto> selected,
                                       Set<String> seenIds,
                                       Map<String, Integer> artistCounts,
                                       int maxPerArtist) {
        if (s.getId() == null || seenIds.contains(s.getId())) return false;
        String primaryArtist = RecommendationRankingEngine.getPrimaryArtistKey(s.getArtistName());
        int count = artistCounts.getOrDefault(primaryArtist, 0);
        if (count >= maxPerArtist) return false;
        seenIds.add(s.getId());
        artistCounts.put(primaryArtist, count + 1);
        selected.add(SongDto.fromEntity(s));
        return true;
    }

    /** Artist ke videos page by page. */
    public PaginatedResponseDto<SongDto> getVideosByArtist(String artistName, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(50, size));
        String cleanArtist = (artistName != null) ? artistName.trim() : "";

        List<Song> songs = songsRepository.findVideosByArtist(cleanArtist, PageRequest.of(safePage, safeSize));
        long totalCount = songsRepository.countVideosByArtist(cleanArtist);

        PaginationMetaDataDto meta = new PaginationMetaDataDto(
                "artist_videos",
                "songs",
                totalCount,
                totalCount,
                0L,
                0L,
                LocalDateTime.now()
        );

        List<SongDto> dtos = songs.stream()
                .map(SongDto::fromEntity)
                .toList();

        return new PaginatedResponseDto<>(dtos, safePage, safeSize, meta);
    }
}
