package me.one_org.melody.Services.Authentication;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import me.one_org.melody.Services.General.StateKv;

/**
 * App users ke login sessions (har device ka ek) Redis me, pehle Postgres "sessions" table tha.
 *
 * <p>Keys (sab "state:" ke neeche, StateKv dekho):
 * <ul>
 *   <li>sess:{userId}:{deviceId} -> session JSON, TTL = expiresAt tak (7 din, har refresh pe aage)</li>
 *   <li>user:sessions:{userId} -> set of deviceIds (list / "baaki sab hatao" ke liye)</li>
 *   <li>sess:token:{sha256(refreshToken)} -> "userId deviceId" (sirf token se logout ke liye)</li>
 * </ul>
 * Refresh token kabhi seedha save nahi hota, sirf uska hash. Set me bacha purana deviceId (jiska session
 * expire ho gaya) padhte waqt saaf ho jaata hai.
 */
@Component
public class UserSessionStore {

    /** Ek device ka session. tokenHash = sha256(refresh token). */
    public record UserSession(String id, String userId, String deviceId, String tokenHash, String deviceName,
                              String ipAddress, String location, LocalDateTime lastActiveAt, LocalDateTime expiresAt,
                              LocalDateTime createdAt, LocalDateTime updatedAt) {

        /** Diya refresh token isi session ka hai? (constant time) */
        public boolean holds(String refreshToken) {
            return refreshToken != null && OtpStore.matches(tokenHash, refreshToken);
        }
    }

    private final StateKv kv;

    public UserSessionStore(StateKv kv) {
        this.kv = kv;
    }

    private static String key(String userId, String deviceId) {
        return "sess:" + userId + ":" + deviceId;
    }

    private static String setKey(String userId) {
        return "user:sessions:" + userId;
    }

    private static String tokenKey(String tokenHash) {
        return "sess:token:" + tokenHash;
    }

    public Optional<UserSession> find(String userId, String deviceId) {
        return kv.get(key(userId, deviceId), UserSession.class);
    }

    /** Short atomic lock to serialize concurrent refreshes for the same (userId, deviceId). */
    public boolean tryLockRefresh(String userId, String deviceId, Duration ttl) {
        try {
            return kv.putIfAbsent("refresh-lock:" + userId + ":" + deviceId, "1", ttl);
        } catch (Exception e) {
            return true; // fail open if lock cannot be acquired due to transient issue
        }
    }

    public void unlockRefresh(String userId, String deviceId) {
        try {
            kv.delete("refresh-lock:" + userId + ":" + deviceId);
        } catch (Exception ignored) {
        }
    }

    /** Naya session ya purane ki jagah (same device). Purane token ka index hat jaata hai. */
    public void save(UserSession s) {
        Duration ttl = Duration.between(LocalDateTime.now(), s.expiresAt());
        find(s.userId(), s.deviceId())
                .filter(old -> !old.tokenHash().equals(s.tokenHash()))
                .ifPresent(old -> kv.delete(tokenKey(old.tokenHash())));
        kv.put(key(s.userId(), s.deviceId()), s, ttl);
        kv.put(tokenKey(s.tokenHash()), s.userId() + " " + s.deviceId(), ttl);
        kv.addToSet(setKey(s.userId()), s.deviceId(), ttl);
    }

    public void delete(String userId, String deviceId) {
        find(userId, deviceId).ifPresent(s -> kv.delete(tokenKey(s.tokenHash())));
        kv.delete(key(userId, deviceId));
        kv.removeFromSet(setKey(userId), deviceId);
    }

    /** User ke saare zinda sessions, naye pehle. */
    public List<UserSession> list(String userId) {
        List<UserSession> out = new ArrayList<>();
        for (String deviceId : kv.members(setKey(userId))) {
            Optional<UserSession> s = find(userId, deviceId);
            if (s.isPresent()) out.add(s.get());
            else kv.removeFromSet(setKey(userId), deviceId);
        }
        out.sort(Comparator.comparing(UserSession::updatedAt, Comparator.nullsLast(Comparator.reverseOrder())));
        return out;
    }

    public int count(String userId) {
        return list(userId).size();
    }

    /** Saare sessions hatao. @return kitne hate */
    public int deleteAll(String userId) {
        List<UserSession> all = list(userId);
        all.forEach(s -> delete(userId, s.deviceId()));
        kv.delete(setKey(userId));
        return all.size();
    }

    /** Is device ko chhod ke baaki sab. */
    public int deleteOthers(String userId, String keepDeviceId) {
        int n = 0;
        for (UserSession s : list(userId)) {
            if (!s.deviceId().equals(keepDeviceId)) {
                delete(userId, s.deviceId());
                n++;
            }
        }
        return n;
    }

    /** Session id se (user ka apna hi). @return 1 hata, 0 nahi mila */
    public int deleteById(String userId, String sessionId) {
        for (UserSession s : list(userId)) {
            if (s.id().equals(sessionId)) {
                delete(userId, s.deviceId());
                return 1;
            }
        }
        return 0;
    }

    /** Refresh token kis session ka hai. */
    public Optional<UserSession> findByRefreshToken(String refreshToken) {
        return kv.get(tokenKey(OtpStore.hash(refreshToken)), String.class)
                .map(v -> v.split(" ", 2))
                .filter(p -> p.length == 2)
                .flatMap(p -> find(p[0], p[1]))
                .filter(s -> s.holds(refreshToken));
    }
}
