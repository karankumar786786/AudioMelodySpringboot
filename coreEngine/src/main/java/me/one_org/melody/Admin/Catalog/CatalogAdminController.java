package me.one_org.melody.Admin.Catalog;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import me.one_org.melody.Admin.Common.Body;

/** /admin/artist/* aur /admin/playlist/* (Django catalog/urls.py). */
@RestController
public class CatalogAdminController {

    private final ArtistAdminService artists;
    private final PlaylistAdminService playlists;

    public CatalogAdminController(ArtistAdminService artists, PlaylistAdminService playlists) {
        this.artists = artists;
        this.playlists = playlists;
    }

    // ---- Artists ----

    @GetMapping("/admin/artist")
    public Map<String, Object> artists(@RequestParam Map<String, String> q) {
        return artists.list(Body.intParam(q.get("page"), 0), Body.intParam(q.get("size"), 20), q.get("search"),
                q.get("status"), q.get("sort"));
    }

    @PostMapping("/admin/artist")
    public ResponseEntity<Map<String, Object>> createArtist(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(artists.create(body));
    }

    @GetMapping("/admin/artist/{id}/songs")
    public Map<String, Object> artistSongs(@PathVariable String id, @RequestParam Map<String, String> q) {
        return artists.songs(id, Body.intParam(q.get("page"), 0), Body.intParam(q.get("size"), 20), q.get("search"));
    }

    @GetMapping("/admin/artist/{id}")
    public Map<String, Object> artist(@PathVariable String id) {
        return artists.get(id);
    }

    @PutMapping("/admin/artist/{id}")
    public ResponseEntity<Map<String, Object>> updateArtist(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(artists.update(id, body));
    }

    @DeleteMapping("/admin/artist/{id}")
    public ResponseEntity<Void> deleteArtist(@PathVariable String id) {
        artists.delete(id);
        return ResponseEntity.status(HttpStatus.ACCEPTED).build();
    }

    // ---- Playlists ----

    @GetMapping("/admin/playlist")
    public Map<String, Object> playlists(@RequestParam Map<String, String> q) {
        return playlists.list(Body.intParam(q.get("page"), 0), Body.intParam(q.get("size"), 20), q.get("search"), q.get("status"));
    }

    @PostMapping("/admin/playlist")
    public ResponseEntity<Map<String, Object>> createPlaylist(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(playlists.create(body));
    }

    @GetMapping("/admin/playlist/{id}/songs")
    public Map<String, Object> playlistSongs(@PathVariable String id, @RequestParam Map<String, String> q) {
        String featured = q.containsKey("featured") ? q.get("featured") : q.get("isFeatured");
        return playlists.songs(id, Body.intParam(q.get("page"), 0), Body.intParam(q.get("size"), 20), q.get("search"), featured);
    }

    @PostMapping({"/admin/playlist/{id}/songs", "/admin/playlist/{id}/songs/add"})
    public Map<String, Object> addSong(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return playlists.addSong(id, body);
    }

    @DeleteMapping("/admin/playlist/{id}/songs/{songId}")
    public Map<String, Object> removeSong(@PathVariable String id, @PathVariable String songId) {
        return playlists.removeSong(id, songId);
    }

    @GetMapping("/admin/playlist/{id}")
    public Map<String, Object> playlist(@PathVariable String id) {
        return playlists.get(id);
    }

    @PutMapping("/admin/playlist/{id}")
    public Map<String, Object> updatePlaylist(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return playlists.update(id, body);
    }

    @DeleteMapping("/admin/playlist/{id}")
    public ResponseEntity<Void> deletePlaylist(@PathVariable String id) {
        playlists.delete(id);
        return ResponseEntity.noContent().build();
    }
}
