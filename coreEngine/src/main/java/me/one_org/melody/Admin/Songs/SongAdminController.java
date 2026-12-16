package me.one_org.melody.Admin.Songs;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import me.one_org.melody.Admin.Common.Body;

/** /admin/song/* (Django catalog/urls.py ke songs routes). Fixed routes (genres) {id} wale se pehle match hote hain. */
@RestController
public class SongAdminController {

    private final SongAdminService songs;

    public SongAdminController(SongAdminService songs) {
        this.songs = songs;
    }

    @GetMapping("/admin/song")
    public Map<String, Object> list(@RequestParam Map<String, String> q) {
        String featured = q.containsKey("featured") ? q.get("featured") : q.get("isFeatured");
        return songs.list(Body.intParam(q.get("page"), 0), Body.intParam(q.get("size"), 20),
                new SongAdminService.Filters(q.get("search"), q.get("status"), q.get("genre"), q.get("language"),
                        q.get("country"), featured, q.get("hasVideo"), q.get("hasFullVideo"), q.get("hasLyrics"),
                        q.get("sort"), q.get("genreExact")));
    }

    @PostMapping("/admin/song")
    public ResponseEntity<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(songs.create(body));
    }

    @GetMapping("/admin/song/genres")
    public List<Map<String, Object>> genres(@RequestParam(name = "limit", required = false) String limit) {
        return songs.genres(Body.intParam(limit, 6));
    }

    @GetMapping("/admin/song/{id}")
    public Map<String, Object> get(@PathVariable String id) {
        return songs.get(id);
    }

    @PutMapping("/admin/song/{id}")
    public Map<String, Object> update(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return songs.update(id, body);
    }

    @DeleteMapping("/admin/song/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        songs.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/admin/song/{id}/featured")
    public Map<String, Object> featured(@PathVariable String id, @RequestBody(required = false) Map<String, Object> body) {
        return songs.featured(id, body);
    }

    @PostMapping("/admin/song/{id}/reprocess-audio")
    public ResponseEntity<Map<String, Object>> reprocessAudio(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(songs.reprocessAudio(id, body));
    }

    @PostMapping("/admin/song/{id}/reprocess-video")
    public ResponseEntity<Map<String, Object>> reprocessVideo(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(songs.reprocessVideo(id, body));
    }

    @PostMapping("/admin/song/{id}/recover-media")
    public ResponseEntity<Map<String, Object>> recoverMedia(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(songs.recoverMedia(id, body));
    }
}
