package me.one_org.melody.Recommendation;

import java.util.LinkedHashMap;
import java.util.Map;

import me.one_org.melody.Dto.Controllers.Api.SongDto;
import me.one_org.melody.Entity.Song;

/**
 * Gaane ki "awaaz ki pehchaan" (all 11 Spotify-style audio features):
 * Core 4:
 * - tempo: BPM (beats per minute) - gaana kitna tez hai
 * - energy: 0..1 - kitna josh / shor
 * - valence: 0..1 - kitna khush (1) ya udaas (0)
 * - danceability: 0..1 - naachne layak kitna
 * Extended 7 (Phase 2):
 * - acousticness: 0..1 - kitna acoustic / unplugged
 * - instrumentalness: 0..1 - kitna instrumental (bina vocals)
 * - liveness: 0..1 - live audience feel
 * - speechiness: 0..1 - rap / spoken word presence
 * - loudness: dBFS (typically -60..0)
 * - key: pitch class 0..11 (C=0, C#=1, ... B=11)
 * - mode: 1 = major, 0 = minor
 * Pata na ho to koi bhi field null ho sakti hai.
 */
public record AudioProfile(
        Double tempo,
        Double energy,
        Double valence,
        Double danceability,
        Double acousticness,
        Double instrumentalness,
        Double liveness,
        Double speechiness,
        Double loudness,
        Integer key,
        Integer mode) {

    /** Backward-compatible 4-arg constructor (extended 7 features = null). */
    public AudioProfile(Double tempo, Double energy, Double valence, Double danceability) {
        this(tempo, energy, valence, danceability, null, null, null, null, null, null, null);
    }

    /** Recombee me in naamon se saare 11 audio features rakhe hain. */
    public static final String[] PROPERTY_NAMES = {
        "tempo", "energy", "valence", "danceability",
        "acousticness", "instrumentalness", "liveness", "speechiness", "loudness", "key", "mode"
    };

    /** Kam se kam ek feature pata hai? */
    public boolean hasAny() {
        return tempo != null || energy != null || valence != null || danceability != null
                || acousticness != null || instrumentalness != null || liveness != null
                || speechiness != null || loudness != null || key != null || mode != null;
    }

    /** Kam se kam ek extended (Phase 2) feature pata hai? */
    public boolean hasExtended() {
        return acousticness != null || instrumentalness != null || liveness != null
                || speechiness != null || loudness != null || key != null || mode != null;
    }

    /** SongDto se profile; kuch na ho to null. */
    public static AudioProfile of(SongDto dto) {
        if (dto == null) return null;
        AudioProfile p = new AudioProfile(
                dto.tempo(), dto.energy(), dto.valence(), dto.danceability(),
                dto.acousticness(), dto.instrumentalness(), dto.liveness(),
                dto.speechiness(), dto.loudness(), dto.key(), dto.mode());
        return p.hasAny() ? p : null;
    }

    /** Song row me rakha profile (Flyway V15 + V31); koi feature na ho to null. */
    public static AudioProfile of(Song song) {
        if (song == null) return null;
        AudioProfile p = new AudioProfile(
                song.getTempo(), song.getEnergy(), song.getValence(), song.getDanceability(),
                song.getAcousticness(), song.getInstrumentalness(), song.getLiveness(),
                song.getSpeechiness(), song.getLoudness(), song.getKey(), song.getMode());
        return p.hasAny() ? p : null;
    }

    /** Recombee ke item values se profile; ek bhi audio feature na ho to null. */
    public static AudioProfile fromValues(Map<String, Object> values) {
        if (values == null) return null;
        AudioProfile p = new AudioProfile(
                number(values.get("tempo")),
                number(values.get("energy")),
                number(values.get("valence")),
                number(values.get("danceability")),
                number(values.get("acousticness")),
                number(values.get("instrumentalness")),
                number(values.get("liveness")),
                number(values.get("speechiness")),
                number(values.get("loudness")),
                integer(values.get("key")),
                integer(values.get("mode")));
        return p.hasAny() ? p : null;
    }

    /** Numeric map (JSONB user_taste.audio_centroid / Redis session drift) se profile. */
    public static AudioProfile fromMap(Map<String, Double> map) {
        if (map == null || map.isEmpty()) return null;
        AudioProfile p = new AudioProfile(
                map.get("tempo"),
                map.get("energy"),
                map.get("valence"),
                map.get("danceability"),
                map.get("acousticness"),
                map.get("instrumentalness"),
                map.get("liveness"),
                map.get("speechiness"),
                map.get("loudness"),
                map.get("key") != null ? (int) Math.round(map.get("key")) : null,
                map.get("mode") != null ? (int) Math.round(map.get("mode")) : null);
        return p.hasAny() ? p : null;
    }

    /** Non-null features ka compact Map (rounded to 4 decimals). */
    public Map<String, Double> toMap() {
        Map<String, Double> m = new LinkedHashMap<>();
        putIfPresent(m, "tempo", tempo);
        putIfPresent(m, "energy", energy);
        putIfPresent(m, "valence", valence);
        putIfPresent(m, "danceability", danceability);
        putIfPresent(m, "acousticness", acousticness);
        putIfPresent(m, "instrumentalness", instrumentalness);
        putIfPresent(m, "liveness", liveness);
        putIfPresent(m, "speechiness", speechiness);
        putIfPresent(m, "loudness", loudness);
        if (key != null) m.put("key", (double) key);
        if (mode != null) m.put("mode", (double) mode);
        return m;
    }

    /**
     * Exponential moving average blend: {@code this * (1 - alpha) + next * alpha}.
     * Null dimensions preserve whichever side is known.
     */
    public AudioProfile blend(AudioProfile next, double alpha) {
        if (next == null || !next.hasAny()) return this;
        double clamped = Math.max(0.0, Math.min(1.0, alpha));
        return new AudioProfile(
                blendDouble(tempo, next.tempo, clamped),
                blendDouble(energy, next.energy, clamped),
                blendDouble(valence, next.valence, clamped),
                blendDouble(danceability, next.danceability, clamped),
                blendDouble(acousticness, next.acousticness, clamped),
                blendDouble(instrumentalness, next.instrumentalness, clamped),
                blendDouble(liveness, next.liveness, clamped),
                blendDouble(speechiness, next.speechiness, clamped),
                blendDouble(loudness, next.loudness, clamped),
                next.key != null && clamped >= 0.5 ? next.key : (key != null ? key : next.key),
                next.mode != null && clamped >= 0.5 ? next.mode : (mode != null ? mode : next.mode));
    }

    private static Double blendDouble(Double base, Double incoming, double alpha) {
        if (base == null) return incoming;
        if (incoming == null) return base;
        double v = base * (1.0 - alpha) + incoming * alpha;
        return Math.round(v * 10000.0) / 10000.0;
    }

    private static void putIfPresent(Map<String, Double> map, String key, Double value) {
        if (value != null && Double.isFinite(value)) {
            map.put(key, Math.round(value * 10000.0) / 10000.0);
        }
    }

    /** Object number hai to Double, warna null. */
    private static Double number(Object o) {
        return o instanceof Number n ? n.doubleValue() : null;
    }

    /** Object number hai to Integer, warna null. */
    private static Integer integer(Object o) {
        return o instanceof Number n ? n.intValue() : null;
    }
}
