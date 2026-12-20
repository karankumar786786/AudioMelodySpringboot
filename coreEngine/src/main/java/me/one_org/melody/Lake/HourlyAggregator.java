package me.one_org.melody.Lake;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.avro.specific.SpecificRecord;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Activity.ActivityTotals;
import me.one_org.melody.Activity.SyncPlan;
import me.one_org.melody.Recommendation.AudioProfile;
import me.oneorg.melody.events.PlayEvent;
import me.oneorg.melody.events.SkipEvent;
import me.oneorg.melody.events.SongFeedback;

/**
 * Har ghante (Inngest cron -> POST /webhook/lake/aggregate): lake bucket ki nayi files padho aur Postgres ke
 * totals me jodo. Pehle ye kaam ActivityConsumer har event pe karta tha; ab DB ko ghante me ek baar chhota
 * transaction milta hai.
 *
 * <p>Ek run:
 * <ol>
 *   <li>Advisory lock - do run saath chalein (retry + cron) to doosra kuch nahi karta.</li>
 *   <li>lake_watermark: har partition ka aakhri gina hua offset. Pehli baar purane melody-activity group se seed.</li>
 *   <li>Bucket me pichhli file ke ek din pehle se list, har line jiska offset watermark se upar ho wo naya.</li>
 *   <li>Ek transaction: total_streams + analytics tables + user_taste + naya watermark. Beech me fail = kuch
 *       nahi likha, agli baar wahi lines phir.</li>
 *   <li>Commit ke baad Recombee / Algolia (best-effort).</li>
 * </ol>
 */
@Service
@Slf4j
public class HourlyAggregator {

    /** pg_try_advisory_xact_lock ki chaabi ("LAKE"). */
    static final long LOCK_KEY = 0x4c414b45L;
    /** Ek run me itni files tak; zyada ho to agla run baaki uthata hai (pehli baar 3 din ka backlog). */
    static final int MAX_FILES_PER_RUN = 500;
    private static final Pattern DATE = Pattern.compile("/date=(\\d{4}-\\d{2}-\\d{2})/");
    /** Archiver ka naam: .../p{partition}-{firstOffset}.jsonl.gz */
    private static final Pattern PARTITION = Pattern.compile("/p(\\d+)-\\d+\\.jsonl\\.gz$");

    private final LakeStore store;
    private final WatermarkSeed seed;
    private final ActivityTotals totals;
    private final UserTasteRepository tastes;
    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final TransactionTemplate tx;
    private final String prefix;
    private final Clock clock;

    @Autowired
    public HourlyAggregator(LakeStore store, WatermarkSeed seed, ActivityTotals totals, UserTasteRepository tastes,
                            JdbcTemplate jdbc, TransactionTemplate tx,
                            @Value("${melody.lake.prefix:lake/activity}") String prefix) {
        this(store, seed, totals, tastes, jdbc, tx, prefix, Clock.systemUTC());
    }

    HourlyAggregator(LakeStore store, WatermarkSeed seed, ActivityTotals totals, UserTasteRepository tastes,
                     JdbcTemplate jdbc, TransactionTemplate tx, String prefix, Clock clock) {
        this.store = store;
        this.seed = seed;
        this.totals = totals;
        this.tastes = tastes;
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
        this.tx = tx;
        this.prefix = prefix.endsWith("/") ? prefix : prefix + "/";
        this.clock = clock;
    }

    /** Ek run ka hisaab (endpoint JSON me lautata hai, Inngest logs me dikhta hai). */
    public record Result(boolean ran, int files, int newEvents, int plays, int skips, int users, boolean more) {
        static Result locked() {
            return new Result(false, 0, 0, 0, 0, 0, false);
        }
    }

    private record Mark(long offset, String key) {}

    private record Outcome(Result result, SyncPlan plan) {}

    public Result run() {
        Outcome out = tx.execute(status -> {
            Boolean got = jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(?)", Boolean.class, LOCK_KEY);
            if (!Boolean.TRUE.equals(got)) return new Outcome(Result.locked(), new SyncPlan());
            return aggregate();
        });
        // Bahar ki services sirf commit ke baad: rollback hua to unhe kuch nahi gaya
        totals.sync(out.plan());
        if (out.result().ran()) {
            log.info("[LAKE] hourly: {} files, {} new events ({} plays, {} skips, {} users){}",
                    out.result().files(), out.result().newEvents(), out.result().plays(), out.result().skips(),
                    out.result().users(), out.result().more() ? ", more left" : "");
        }
        return out.result();
    }

    private Outcome aggregate() {
        Map<Integer, Mark> marks = loadMarks();
        if (marks.isEmpty()) {
            seed.countedUpTo().forEach((p, offset) -> marks.put(p, new Mark(offset, null)));
        }

        List<String> keys = store.list(prefix, listFrom(marks));
        boolean more = keys.size() > MAX_FILES_PER_RUN;
        if (more) keys = keys.subList(0, MAX_FILES_PER_RUN);

        List<SpecificRecord> fresh = new ArrayList<>();
        Map<Integer, Mark> next = new HashMap<>(marks);
        for (String key : keys) {
            for (LakeLine line : LakeLine.parse(key, store.get(key))) {
                long done = next.containsKey(line.partition()) ? next.get(line.partition()).offset() : -1L;
                if (line.offset() <= done) continue;
                Mark old = next.get(line.partition());
                next.put(line.partition(), new Mark(line.offset(), old == null ? null : old.key()));
                if (line.event() != null) fresh.add(line.event());
            }
            // Bina naye lines wali file bhi us partition ki listing aage badhaye
            Matcher pm = PARTITION.matcher(key);
            if (pm.find()) {
                int part = Integer.parseInt(pm.group(1));
                Mark m = next.getOrDefault(part, new Mark(-1L, null));
                if (m.key() == null || m.key().compareTo(key) < 0) next.put(part, new Mark(m.offset(), key));
            }
        }

        // App batch dobara bhejta hai (retry) to wahi event_id naye offset pe aata hai - ek run me ek hi baar gino.
        // (Retry seconds me hota hai, to lagbhag hamesha usi run me padta hai; ghante ki seema pe pada to do baar gina jaayega.)
        List<PlayEvent> plays = new ArrayList<>();
        List<SkipEvent> skips = new ArrayList<>();
        List<SongFeedback> feedbacks = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (SpecificRecord e : fresh) {
            if (e instanceof PlayEvent p && firstTime(seen, p.getMeta().getEventId())) plays.add(p);
            else if (e instanceof SkipEvent s && firstTime(seen, s.getMeta().getEventId())) skips.add(s);
            else if (e instanceof SongFeedback f && firstTime(seen, f.getMeta().getEventId())) feedbacks.add(f);
        }
        // Delete ho chuke songs / users ke events chhod do (foreign keys)
        List<String> allSongIds = new ArrayList<>(ids(plays, skips));
        feedbacks.forEach(f -> { if (f.getSongId() != null) allSongIds.add(f.getSongId()); });
        Set<String> songs = existing("songs", allSongIds);
        List<String> allUserIds = new ArrayList<>();
        plays.forEach(p -> { if (p.getUserId() != null) allUserIds.add(p.getUserId()); });
        skips.forEach(s -> { if (s.getUserId() != null) allUserIds.add(s.getUserId()); });
        feedbacks.forEach(f -> { if (f.getUserId() != null) allUserIds.add(f.getUserId()); });
        Set<String> users = existing("users", allUserIds);
        plays = plays.stream().filter(p -> songs.contains(p.getSongId()) && users.contains(p.getUserId())).toList();
        skips = skips.stream().filter(s -> songs.contains(s.getSongId())).toList();
        feedbacks = feedbacks.stream().filter(f -> songs.contains(f.getSongId()) && users.contains(f.getUserId())).toList();

        totals.addStreams(plays);
        totals.writeAnalytics(plays, skips);
        List<SkipEvent> userSkips = skips.stream().filter(s -> s.getUserId() != null && users.contains(s.getUserId())).toList();
        int tasteUsers = updateTastes(plays, userSkips, feedbacks);
        saveMarks(next);

        Result result = new Result(true, keys.size(), fresh.size(), plays.size(), skips.size(), tasteUsers, more);
        return new Outcome(result, SyncPlan.of(fresh));
    }

    /**
     * Listing kahan se: sabse purani partition ki aakhri file ke din se ek din pehle. Ek din peeche isliye ki
     * ghante ki file kabhi der se aa sakti hai (retry); offset filter duplicate rok deta hai.
     */
    String listFrom(Map<Integer, Mark> marks) {
        LocalDate oldest = null;
        for (Mark m : marks.values()) {
            if (m.key() == null) return null;
            Matcher d = DATE.matcher(m.key());
            if (!d.find()) return null;
            LocalDate day = LocalDate.parse(d.group(1));
            if (oldest == null || day.isBefore(oldest)) oldest = day;
        }
        return oldest == null ? null : prefix + "date=" + oldest.minusDays(1) + "/";
    }

    /** user_taste me har user ke naye plays (genres songs table se). */
    /** event_id pehli baar dikha? (Bina id wale events hamesha gine jaate hain.) */
    private static boolean firstTime(Set<String> seen, CharSequence eventId) {
        return eventId == null || seen.add(eventId.toString());
    }

    private int updateTastes(List<PlayEvent> plays, List<SkipEvent> skips, List<SongFeedback> feedbacks) {
        if (plays.isEmpty() && skips.isEmpty() && feedbacks.isEmpty()) return 0;

        Set<String> userIds = new java.util.LinkedHashSet<>();
        Map<String, List<PlayEvent>> playsByUser = new LinkedHashMap<>();
        Map<String, List<SkipEvent>> skipsByUser = new LinkedHashMap<>();
        Map<String, List<SongFeedback>> feedbackByUser = new LinkedHashMap<>();

        plays.forEach(p -> {
            userIds.add(p.getUserId());
            playsByUser.computeIfAbsent(p.getUserId(), u -> new ArrayList<>()).add(p);
        });
        skips.forEach(s -> {
            userIds.add(s.getUserId());
            skipsByUser.computeIfAbsent(s.getUserId(), u -> new ArrayList<>()).add(s);
        });
        feedbacks.forEach(f -> {
            userIds.add(f.getUserId());
            feedbackByUser.computeIfAbsent(f.getUserId(), u -> new ArrayList<>()).add(f);
        });

        List<String> songIds = new ArrayList<>();
        plays.forEach(p -> songIds.add(p.getSongId()));
        skips.forEach(s -> songIds.add(s.getSongId()));
        feedbacks.forEach(f -> songIds.add(f.getSongId()));

        Map<String, UserTaste.SongMeta> metas = new HashMap<>();
        if (!songIds.isEmpty()) {
            named.query("""
                    SELECT id, genre, artist_name, tempo, energy, valence, danceability,
                           acousticness, instrumentalness, liveness, speechiness, loudness, "key", mode
                    FROM songs WHERE id IN (:ids)
                    """,
                    Map.of("ids", songIds.stream().distinct().toList()),
                    rs -> {
                        AudioProfile audio = new AudioProfile(
                                nullableDouble(rs, "tempo"),
                                nullableDouble(rs, "energy"),
                                nullableDouble(rs, "valence"),
                                nullableDouble(rs, "danceability"),
                                nullableDouble(rs, "acousticness"),
                                nullableDouble(rs, "instrumentalness"),
                                nullableDouble(rs, "liveness"),
                                nullableDouble(rs, "speechiness"),
                                nullableDouble(rs, "loudness"),
                                nullableInt(rs, "key"),
                                nullableInt(rs, "mode"));
                        metas.put(rs.getString("id"), new UserTaste.SongMeta(
                                rs.getString("genre"),
                                rs.getString("artist_name"),
                                audio.hasAny() ? audio : null));
                    });
        }

        Instant now = clock.instant();
        for (String userId : userIds) {
            UserTaste updated = tastes.find(userId).orElse(UserTaste.empty()).withSignals(
                    playsByUser.getOrDefault(userId, List.of()),
                    skipsByUser.getOrDefault(userId, List.of()),
                    feedbackByUser.getOrDefault(userId, List.of()),
                    metas,
                    now);
            tastes.save(userId, updated);
        }
        return userIds.size();
    }

    private static Double nullableDouble(java.sql.ResultSet rs, String col) throws java.sql.SQLException {
        double v = rs.getDouble(col);
        return rs.wasNull() ? null : v;
    }

    private static Integer nullableInt(java.sql.ResultSet rs, String col) throws java.sql.SQLException {
        int v = rs.getInt(col);
        return rs.wasNull() ? null : v;
    }

    private Set<String> existing(String table, List<String> ids) {
        Set<String> found = new HashSet<>();
        if (ids.isEmpty()) return found;
        // table naam code se aata hai (songs / users), user input se nahi
        named.query("SELECT id FROM " + table + " WHERE id IN (:ids)", Map.of("ids", ids.stream().distinct().toList()),
                rs -> { found.add(rs.getString(1)); });
        return found;
    }

    private static List<String> ids(List<PlayEvent> plays, List<SkipEvent> skips) {
        List<String> out = new ArrayList<>();
        plays.forEach(p -> out.add(p.getSongId()));
        skips.forEach(s -> out.add(s.getSongId()));
        return out;
    }

    private Map<Integer, Mark> loadMarks() {
        Map<Integer, Mark> marks = new HashMap<>();
        jdbc.query("SELECT kafka_partition, last_offset, last_key FROM lake_watermark",
                rs -> { marks.put(rs.getInt(1), new Mark(rs.getLong(2), rs.getString(3))); });
        return marks;
    }

    private void saveMarks(Map<Integer, Mark> marks) {
        marks.forEach((p, m) -> jdbc.update("""
                INSERT INTO lake_watermark (kafka_partition, last_offset, last_key, updated_at) VALUES (?, ?, ?, now())
                ON CONFLICT (kafka_partition) DO UPDATE SET last_offset = EXCLUDED.last_offset,
                  last_key = EXCLUDED.last_key, updated_at = now()
                """, p, m.offset(), m.key()));
    }
}
