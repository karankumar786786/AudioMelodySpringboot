package me.one_org.melody.Admin.Common;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Catalog health ke issues ki SQL conditions (Django catalog/health.py jaisi). "songs s" alias pe chalti hain.
 *   missingGenre          genre khaali
 *   missingCover          image_key khaali
 *   missingAudioFeatures  tempo/energy/valence/danceability me se koi khaali
 *   missingLyrics         lrclib_id khaali ya "0"
 *   notIndexed            kisi linked job (jobs.song_id = s.id ya jobs.id = s.job_id) ne search + recommendation
 *                         dono save nahi kiye
 */
public final class CatalogHealth {

    public static final List<String> ISSUES =
            List.of("missingGenre", "missingCover", "missingAudioFeatures", "missingLyrics", "notIndexed");

    public static final Map<String, String> CONDITIONS = new LinkedHashMap<>();

    static {
        CONDITIONS.put("missingGenre", "(s.genre IS NULL OR s.genre = '')");
        CONDITIONS.put("missingCover", "(s.image_key IS NULL OR s.image_key = '')");
        CONDITIONS.put("missingAudioFeatures",
                "(s.tempo IS NULL OR s.energy IS NULL OR s.valence IS NULL OR s.danceability IS NULL)");
        CONDITIONS.put("missingLyrics", "(s.lrclib_id IS NULL OR s.lrclib_id IN ('', '0'))");
        CONDITIONS.put("notIndexed", """
                (NOT EXISTS (SELECT 1 FROM jobs j WHERE (j.song_id = s.id OR j.id = s.job_id)
                             AND j.saved_in_search AND j.saved_in_recommendation))""");
    }

    private CatalogHealth() {}

    /** Kisi bhi issue wale songs ki condition (OR). */
    public static String anyIssue() {
        return "(" + String.join(" OR ", CONDITIONS.values()) + ")";
    }
}
