package me.one_org.melody.Admin.Dashboard;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import me.one_org.melody.Admin.Common.AdminJson;
import me.one_org.melody.Admin.Common.CatalogHealth;
import me.one_org.melody.Admin.Common.JobProgress;
import me.one_org.melody.Entity.PaginationMetaData;
import me.one_org.melody.Services.General.PaginationMetaDataService;

/** Admin dashboard ke counters, recent / top songs, jobs, sign-ups aur global search (Django dashboard/views.py jaisa). */
@Service
public class DashboardService {

    private final JdbcClient jdbc;
    private final PaginationMetaDataService pagination;
    private final PipelineQueueService queues;
    private final SystemHealthService health;

    public DashboardService(JdbcClient jdbc, PaginationMetaDataService pagination, PipelineQueueService queues,
                            SystemHealthService health) {
        this.jdbc = jdbc;
        this.pagination = pagination;
        this.queues = queues;
        this.health = health;
    }

    public Map<String, Object> stats() {
        PaginationMetaData songs = pagination.getMetaData("SongsEntity");
        PaginationMetaData artists = pagination.getMetaData("ArtistsEntity");
        PaginationMetaData playlists = pagination.getMetaData("PlaylistsEntity");
        PaginationMetaData users = pagination.getMetaData("UsersEntity");

        // Saare akele numbers ek hi query me (DB door ho to har query ek round trip hai)
        Map<String, Object> c = jdbc.sql("""
                SELECT (SELECT count(*) FROM jobs) AS total,
                       (SELECT count(*) FROM jobs WHERE status = 'PENDING') AS pending,
                       (SELECT count(*) FROM jobs WHERE status = 'FAILED') AS failed,
                       (SELECT count(*) FROM jobs WHERE status = 'PROCESSING') AS processing,
                       (SELECT count(*) FROM jobs WHERE status = 'COMPLETED') AS completed,
                       (SELECT count(*) FROM songs WHERE is_featured AND status = 'ACTIVE') AS featured,
                       (SELECT coalesce(sum(total_streams), 0) FROM song_metadata) AS streams,
                       (SELECT count(*) FROM admin_users) AS admins,
                       (SELECT count(*) FROM admin_users WHERE role = 'SUPER_ADMIN') AS super_admins,
                       (SELECT count(DISTINCT user_id) FROM user_playlists) AS users_with_playlists,
                       (SELECT count(*) FROM user_playlists) AS user_playlists,
                       (SELECT count(*) FROM songs s WHERE s.status = 'ACTIVE' AND """ + CatalogHealth.anyIssue() + """
                       ) AS catalog_issues
                """).query().singleRow();

        List<Map<String, Object>> recentSongs = jdbc.sql("""
                SELECT s.*, m.total_streams FROM songs s LEFT JOIN song_metadata m ON m.song_id = s.id
                 WHERE s.status = 'ACTIVE' ORDER BY s.created_at DESC LIMIT 5
                """).query().listOfRows().stream().map(AdminJson::song).toList();
        List<Map<String, Object>> recentJobRows = jdbc.sql("SELECT * FROM jobs ORDER BY created_at DESC LIMIT 5")
                .query().listOfRows();

        List<Map<String, Object>> topSongs = jdbc.sql("""
                SELECT s.id, s.title, s.artist_name, s.image_key, m.total_streams
                  FROM song_metadata m JOIN songs s ON s.id = m.song_id
                 WHERE s.status = 'ACTIVE' ORDER BY m.total_streams DESC LIMIT 6
                """).query((rs, i) -> {
                    Map<String, Object> t = new LinkedHashMap<>();
                    t.put("id", rs.getString(1));
                    t.put("title", rs.getString(2));
                    t.put("artistName", rs.getString(3));
                    t.put("imageKey", rs.getString(4));
                    t.put("streams", rs.getLong(5));
                    return t;
                }).list();

        List<Map<String, Object>> signups = jdbc.sql("""
                SELECT to_char(date_trunc('month', created_at), 'YYYY-MM') AS month, count(*) AS count
                  FROM users WHERE created_at IS NOT NULL GROUP BY 1 ORDER BY 1
                """).query((rs, i) -> {
                    Map<String, Object> t = new LinkedHashMap<>();
                    t.put("month", rs.getString(1));
                    t.put("count", rs.getLong(2));
                    return t;
                }).list();

        Map<String, Object> d = new LinkedHashMap<>();
        d.put("totalSongs", songs.getTotalCount());
        d.put("activeSongs", songs.getActiveCount());
        d.put("featuredSongs", c.get("featured"));
        d.put("totalStreams", ((Number) c.get("streams")).longValue());
        d.put("totalArtists", artists.getTotalCount());
        d.put("activeArtists", artists.getActiveCount());
        d.put("totalPlaylists", playlists.getTotalCount());
        d.put("activePlaylists", playlists.getActiveCount());
        d.put("totalUsers", users.getTotalCount());
        d.put("activeUsers", users.getActiveCount());
        d.put("blockedUsers", users.getBlockedCount());
        d.put("totalJobs", c.get("total"));
        d.put("pendingJobs", c.get("pending"));
        d.put("failedJobs", c.get("failed"));
        d.put("processingJobs", c.get("processing"));
        d.put("completedJobs", c.get("completed"));
        d.put("recentSongs", recentSongs);
        d.put("recentJobs", recentJobRows.stream().map(AdminJson::job).toList());
        d.put("recentUploads", recentJobRows.stream().map(JobProgress::toDto).toList());
        d.put("adminCount", c.get("admins"));
        d.put("superAdminCount", c.get("super_admins"));
        d.put("usersWithPlaylists", c.get("users_with_playlists"));
        d.put("userPlaylistsTotal", c.get("user_playlists"));
        d.put("queueStats", queues.summary());
        d.put("mostPlayedSong", topSongs.isEmpty() ? null : topSongs.get(0));
        d.put("topSongs", topSongs);
        d.put("signupsByMonth", signups);
        d.put("catalogIssueCount", c.get("catalog_issues"));
        d.put("systemHealth", health.health());
        return d;
    }

    /** Songs, artists, playlists naam se (q kam se kam 2 akshar), har ek ke 15 tak. */
    public Map<String, Object> search(String rawQ) {
        String q = rawQ == null ? "" : rawQ.trim();
        if (q.length() < 2) return Map.of("songs", List.of(), "artists", List.of(), "playlists", List.of());
        String like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        var songs = jdbc.sql("""
                SELECT id, title, artist_name, image_key, duration FROM songs
                 WHERE status = 'ACTIVE' AND (title ILIKE :q OR artist_name ILIKE :q OR album ILIKE :q OR genre ILIKE :q
                       OR country ILIKE :q OR language ILIKE :q)
                 ORDER BY created_at DESC LIMIT 15
                """).param("q", like).query((rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getString(1));
                    m.put("title", rs.getString(2));
                    m.put("artistName", rs.getString(3));
                    m.put("imageKey", rs.getString(4));
                    m.put("duration", rs.getObject(5));
                    return m;
                }).list();
        var artists = jdbc.sql("""
                SELECT id, name, cover_image_key, about FROM artists
                 WHERE status = 'ACTIVE' AND name ILIKE :q ORDER BY created_at DESC LIMIT 15
                """).param("q", like).query((rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getString(1));
                    m.put("name", rs.getString(2));
                    m.put("coverImageKey", rs.getString(3));
                    m.put("about", rs.getString(4));
                    return m;
                }).list();
        var playlists = jdbc.sql("""
                SELECT id, name, cover_image_key, description FROM playlists
                 WHERE status = 'ACTIVE' AND name ILIKE :q ORDER BY created_at DESC LIMIT 15
                """).param("q", like).query((rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getString(1));
                    m.put("name", rs.getString(2));
                    m.put("coverImageKey", rs.getString(3));
                    m.put("description", rs.getString(4));
                    return m;
                }).list();
        return Map.of("songs", songs, "artists", artists, "playlists", playlists);
    }
}
