package me.one_org.melody.Services.Authentication;

import java.time.Duration;

import org.springframework.stereotype.Component;

import me.one_org.melody.Services.General.StateKv;

/**
 * Rotate hue purane refresh tokens ka grace record: do tab / do request ek saath refresh karein to purana token
 * kuch der chalta rahe. Redis key "state:rotated:{sha256(token)}" -> session id, grace jitna TTL.
 */
@Component
public class RotatedTokenStore {

    private final StateKv kv;

    public RotatedTokenStore(StateKv kv) {
        this.kv = kv;
    }

    private static String key(String token) {
        return "rotated:" + OtpStore.hash(token);
    }

    public void record(String oldToken, String sessionId, Duration grace) {
        recordHash(OtpStore.hash(oldToken), sessionId, grace);
    }

    /** Jab asli token nahi, sirf uska sha256 pata ho. */
    public void recordHash(String tokenHash, String sessionId, Duration grace) {
        kv.put("rotated:" + tokenHash, sessionId, grace);
    }

    public boolean inGrace(String token, String sessionId) {
        return kv.get(key(token), String.class).map(sessionId::equals).orElse(false);
    }

    public void remove(String token) {
        kv.delete(key(token));
    }
}
