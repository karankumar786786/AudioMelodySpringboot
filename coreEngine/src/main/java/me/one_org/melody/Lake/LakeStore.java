package me.one_org.melody.Lake;

/** Lake file kahan jaaye (prod me Neon bucket). Interface taaki test me fake store de sakein. */
public interface LakeStore {

    /** key pe gzipped JSON Lines rakho. Wahi key dobara aaye to overwrite (retry safe). */
    void put(String key, byte[] gzippedJsonLines);
}
