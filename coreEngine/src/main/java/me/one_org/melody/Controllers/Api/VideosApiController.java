package me.one_org.melody.Controllers.Api;

import java.util.List;
import java.util.concurrent.TimeUnit;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.constraints.NotBlank;
import me.one_org.melody.Dto.Controllers.PaginatedResponseDto;
import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Security.CurrentUser;
import me.one_org.melody.Security.CustomUserDetails;
import me.one_org.melody.Services.Api.VideosApiService;

/**
 * Music videos ki API: browse, trending, popular, related, artist ke videos.
 *
 * Controller = HTTP request ka pehla stop. Ye sirf request padhta hai, service ko kaam deta hai,
 * aur response (JSON) lautata hai. Asli logic service me hai.
 */
@RestController
@RequestMapping("/api/videos")
@Validated
public class VideosApiController {

    private final VideosApiService videosApiService;

    public VideosApiController(VideosApiService videosApiService) {
        this.videosApiService = videosApiService;
    }

    /**
     * GET /api/videos - videos page by page, optional genre/language filter.
     * sort: "latest" (default), "popular", "trending"
     */
    @GetMapping
    public ResponseEntity<PaginatedResponseDto<SongDto>> getVideos(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(required = false) String genre,
            @RequestParam(required = false) String language,
            @RequestParam(defaultValue = "latest") String sort
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePublic())
                .body(videosApiService.getVideos(page, size, genre, language, sort));
    }

    /** GET /api/videos/trending - trending videos (history ke score se). */
    @GetMapping("/trending")
    public ResponseEntity<List<SongDto>> getTrendingVideos(
            @RequestParam(defaultValue = "15") int limit,
            @RequestParam(defaultValue = "7d") String window,
            @RequestParam(required = false) String genre,
            @RequestParam(required = false) String language
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePublic())
                .body(videosApiService.getTrendingVideos(limit, window, genre, language));
    }

    /** GET /api/videos/popular - sabse zyada streams wale videos. */
    @GetMapping("/popular")
    public ResponseEntity<List<SongDto>> getPopularVideos(
            @RequestParam(defaultValue = "15") int limit,
            @RequestParam(required = false) String genre,
            @RequestParam(required = false) String language
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(10, TimeUnit.MINUTES).cachePublic())
                .body(videosApiService.getPopularVideos(limit, genre, language));
    }

    /** GET /api/videos/for-you?limit=12 - home page ke liye user ke personalized music videos. */
    @GetMapping("/for-you")
    public ResponseEntity<List<SongDto>> getVideosForYou(
            @CurrentUser CustomUserDetails currentUser,
            @RequestParam(defaultValue = "12") int limit
    ) {
        String userId = currentUser != null ? currentUser.getId() : null;
        return ResponseEntity.ok(videosApiService.getVideosForYou(userId, limit));
    }

    /** GET /api/videos/{id}/similar - right panel ke liye sound-first + artist/album affinity similar videos. */
    @GetMapping("/{id}/similar")
    public ResponseEntity<List<SongDto>> getSimilarVideos(
            @PathVariable @NotBlank(message = "Song ID is required") String id,
            @RequestParam(required = false) String excludeIds,
            @RequestParam(defaultValue = "10") int limit
    ) {
        List<String> excludedList = (excludeIds != null && !excludeIds.isBlank())
                ? List.of(excludeIds.split(","))
                : List.of();
        return ResponseEntity.ok(videosApiService.getSimilarVideos(id, excludedList, limit));
    }

    /** GET /api/videos/{id}/related - "Up next": is video se jude videos (artist, genre, phir popular). */
    @GetMapping("/{id}/related")
    public ResponseEntity<List<SongDto>> getRelatedVideos(
            @PathVariable @NotBlank(message = "Song ID is required") String id,
            @RequestParam(defaultValue = "10") int limit
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(10, TimeUnit.MINUTES).cachePublic())
                .body(videosApiService.getRelatedVideos(id, limit));
    }

    /** GET /api/videos/artist/{artistName} - ek artist ke videos, page by page. */
    @GetMapping("/artist/{artistName}")
    public ResponseEntity<PaginatedResponseDto<SongDto>> getVideosByArtist(
            @PathVariable @NotBlank(message = "Artist name is required") String artistName,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(10, TimeUnit.MINUTES).cachePublic())
                .body(videosApiService.getVideosByArtist(artistName, page, size));
    }
}

