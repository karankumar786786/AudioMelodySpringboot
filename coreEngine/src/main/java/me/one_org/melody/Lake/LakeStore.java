package me.one_org.melody.Lake;

import java.util.List;

/** Lake files kahan rehti hain (prod me private Neon bucket). Interface taaki test me fake store de sakein. */
public interface LakeStore {

    /** key pe gzipped JSON Lines rakho. Wahi key dobara aaye to overwrite (retry safe). */
    void put(String key, byte[] gzippedJsonLines);

    /** prefix ke neeche ki saari keys, naam ke order me, startAfter ke baad wali (null = shuru se). */
    List<String> list(String prefix, String startAfter);

    /** Ek file ke bytes (gzipped). */
    byte[] get(String key);
}
