package me.one_org.melody.Services.Api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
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
import me.one_org.melody.Dto.Controllers.Api.PlaylistDto;
import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Entity.PaginationMetaData;
import me.one_org.melody.Entity.Playlist;
import me.one_org.melody.Enums.StatusEnum;
import me.one_org.melody.Exceptions.ResourceNotFoundException;
import me.one_org.melody.Repository.PlaylistsRepository;
import me.one_org.melody.Services.General.PaginationMetaDataService;

/**
 * Official playlists padhne ka logic (cache ke saath).
 *
 * Service = asli business logic. Controller isko call karta hai, ye repositories (DB), cache aur
 * bahar ki services (Recombee, Algolia) ko use karta hai.
 * @Transactional(readOnly = true) = by default sirf padhne wale DB transactions (thode fast);
 * jo methods data badalte hain un pe alag se @Transactional laga hai.
 * @Cacheable = result Redis me cache hota hai (RedisConfig dekho).
 */
@Service
@Transactional(readOnly = true)
public class PlaylistApiService {

    private final PlaylistsRepository playlistsRepository;
    private final PaginationMetaDataService paginationMetaDataService;
    private final ArtistApiService artistApiService;
    private final UserGenrePreferenceService userGenrePreferenceService;

    public PlaylistApiService(PlaylistsRepository playlistsRepository,
                              PaginationMetaDataService paginationMetaDataService,
                              ArtistApiService artistApiService,
                              UserGenrePreferenceService userGenrePreferenceService) {
        this.playlistsRepository = playlistsRepository;
        this.paginationMetaDataService = paginationMetaDataService;
        this.artistApiService = artistApiService;
        this.userGenrePreferenceService = userGenrePreferenceService;
    }

    /** Playlists page by page. */
    public List<PlaylistDto> getPlaylistsPaginated(int page, int size) {
        if (size <= 0 || page < 0) return List.of();

        PaginationMetaData meta = paginationMetaDataService.getMetaData("PlaylistsEntity");
        if (meta != null && meta.getTotalCount() > 0 && (long) page * size >= meta.getTotalCount()) {
            return List.of();
        }

        return playlistsRepository.findAllPaginated(page, size).stream()
                .map(PlaylistDto::fromEntity)
                .toList();
    }

    /** Home page ke limited playlists: pehle user ke history/favourites/followed artists/genres se match hone wale, baaki active playlists se fill (max 20). */
    public List<PlaylistDto> getHomePlaylistsForUser(String userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 20));
        List<Playlist> candidatePlaylists = new ArrayList<>(
                playlistsRepository.findAllPaginated(0, Math.max(safeLimit * 5, 50)).stream()
                        .filter(p -> p.getStatus() == StatusEnum.ACTIVE && p.getTotalSongs() > 0)
                        .toList()
        );

        List<PlaylistDto> result = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        if (userId != null && !userId.isBlank()) {
            Map<String, Playlist> byId = new HashMap<>();
            for (Playlist p : candidatePlaylists) {
                if (p.getId() != null) {
                    byId.put(p.getId(), p);
                }
            }

            // 1. History/favourites score tier (har request pe tier ke andar shuffle taaki alag mix mile)
            List<String> historyFavIds = new ArrayList<>(
                    playlistsRepository.findPersonalizedPlaylistIds(userId, PageRequest.of(0, safeLimit * 3))
            );
            Collections.shuffle(historyFavIds);
            for (String pid : historyFavIds) {
                if (result.size() >= safeLimit) break;
                Playlist p = byId.get(pid);
                if (p != null && seenIds.add(pid)) {
                    result.add(PlaylistDto.fromEntity(p));
                }
            }

            // 2. Followed artists ke naam match hone wali playlists (shuffled)
            if (result.size() < safeLimit) {
                List<String> followedNames = artistApiService.getFollowedArtists(userId).stream()
                        .map(ArtistDto::name)
                        .filter(n -> n != null && !n.isBlank())
                        .map(n -> n.trim().toLowerCase(Locale.ROOT))
                        .toList();
                if (!followedNames.isEmpty()) {
                    List<Playlist> artistMatches = new ArrayList<>();
                    for (Playlist p : candidatePlaylists) {
                        String pname = p.getName() != null ? p.getName().toLowerCase(Locale.ROOT) : "";
                        if (followedNames.stream().anyMatch(pname::contains)) {
                            artistMatches.add(p);
                        }
                    }
                    Collections.shuffle(artistMatches);
                    for (Playlist p : artistMatches) {
                        if (result.size() >= safeLimit) break;
                        if (p.getId() != null && seenIds.add(p.getId())) {
                            result.add(PlaylistDto.fromEntity(p));
                        }
                    }
                }
            }

            // 3. Onboarding preferred genres match hone wali playlists (shuffled)
            if (result.size() < safeLimit) {
                List<String> genres = userGenrePreferenceService.getPreferences(userId).stream()
                        .filter(g -> g != null && !g.isBlank())
                        .map(g -> g.trim().toLowerCase(Locale.ROOT))
                        .toList();
                if (!genres.isEmpty()) {
                    List<Playlist> genreMatches = new ArrayList<>();
                    for (Playlist p : candidatePlaylists) {
                        String pname = p.getName() != null ? p.getName().toLowerCase(Locale.ROOT) : "";
                        if (genres.stream().anyMatch(pname::contains)) {
                            genreMatches.add(p);
                        }
                    }
                    Collections.shuffle(genreMatches);
                    for (Playlist p : genreMatches) {
                        if (result.size() >= safeLimit) break;
                        if (p.getId() != null && seenIds.add(p.getId())) {
                            result.add(PlaylistDto.fromEntity(p));
                        }
                    }
                }
            }
        }

        // 4. Fill remaining slots with shuffled active playlists
        Collections.shuffle(candidatePlaylists);
        for (Playlist p : candidatePlaylists) {
            if (result.size() >= safeLimit) break;
            if (p.getId() != null && seenIds.add(p.getId())) {
                result.add(PlaylistDto.fromEntity(p));
            }
        }

        return result;
    }

    /** Playlists ke counts. */
    public PaginationMetaDataDto getPaginationMetaData() {
        PaginationMetaData meta = paginationMetaDataService.getMetaData("PlaylistsEntity");
        return PaginationMetaDataDto.fromEntity(meta);
    }

    /** Saari playlists (cache me). */
    @Cacheable(value = "playlist_lists", key = "'all'")
    public List<PlaylistDto> getAllPlaylists() {
        return playlistsRepository.findAllPaginated(0, 100).stream()
                .map(PlaylistDto::fromEntity)
                .toList();
    }

    /** Id se playlist (cache me). Na mile to 404. */
    @Cacheable(value = "playlists", key = "#id")
    public PlaylistDto getPlaylistById(String id) {
        Playlist playlist = playlistsRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Playlist not found with id: " + id));
        return PlaylistDto.fromEntity(playlist);
    }

    /** Playlist ke songs page by page. */
    public List<SongDto> getPlaylistSongsPaginated(String id, int page, int size) {
        if (id == null || id.isBlank() || size <= 0 || page < 0) return List.of();

        PlaylistDto playlist = getPlaylistById(id);
        if (playlist.totalSongs() > 0 && (long) page * size >= playlist.totalSongs()) {
            return List.of();
        }

        return playlistsRepository.findSongsByPlaylistIdPaginated(id, page, size).stream()
                .map(SongDto::fromEntity)
                .toList();
    }

    /** Playlist me kitne songs. */
    public PaginationMetaDataDto getPlaylistSongsPaginationMetaData(String id) {
        PlaylistDto playlist = getPlaylistById(id);
        long count = playlist.totalSongs();
        return new PaginationMetaDataDto(
                "meta_playlist_songs_" + id,
                "PlaylistSongs_" + id,
                count,
                count,
                0L,
                0L,
                java.time.LocalDateTime.now()
        );
    }
}
