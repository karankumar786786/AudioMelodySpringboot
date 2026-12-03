package me.oneorg.melody.streams.config;

/** "30 second rule": ek play kab official stream ginta hai. activity, sync aur analytics teeno yahi use karte hain. */
public final class QualifiedStream {

    private QualifiedStream() {}

    /**
     * Play tab stream ginta hai jab 30 second suna ho, ya 30 second se chhote gaane ka aadha.
     * Duration pata na ho to 180 second (3 min) maan lete hain.
     */
    public static boolean qualifies(double ratio, Long durationMs) {
        long duration = durationMs != null && durationMs > 0 ? durationMs : 180_000L;
        double listenedMs = ratio * duration;
        return listenedMs >= 30_000 || (duration < 30_000 && ratio >= 0.5);
    }
}
