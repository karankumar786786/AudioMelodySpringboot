package me.one_org.melody.Services.Authentication;

import java.util.List;

import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Dto.Controllers.User.UserSessionDto;
import me.one_org.melody.Exceptions.BadRequestException;

/**
 * User ke login sessions: list, ek device ko logout, baaki sab ko logout.
 */
@Service
@Slf4j
public class UserSessionService {

    private final UserSessionStore sessions;

    public UserSessionService(UserSessionStore sessions) {
        this.sessions = sessions;
    }

    /** Saare sessions; jiska deviceId = currentDeviceId wo isCurrent = true. */
    public List<UserSessionDto> getUserSessions(String userId, String currentDeviceId) {
        if (userId == null || userId.isBlank()) {
            throw new BadRequestException("User ID is required");
        }
        if (currentDeviceId == null || currentDeviceId.isBlank()) {
            throw new BadRequestException("Device ID is required");
        }
        return sessions.list(userId).stream()
                .map(s -> new UserSessionDto(
                        s.id(),
                        s.deviceId(),
                        s.deviceName() != null ? s.deviceName() : "Unknown Device",
                        s.ipAddress() != null ? s.ipAddress() : "Unknown IP",
                        s.location() != null ? s.location() : "Unknown Location",
                        s.lastActiveAt() != null ? s.lastActiveAt() : s.updatedAt(),
                        s.expiresAt(),
                        s.createdAt(),
                        s.updatedAt(),
                        currentDeviceId.equals(s.deviceId())
                ))
                .toList();
    }

    /** Ek session hatao (sirf apna). Na mile to bhi koi error nahi - bas 0 rows hatin. */
    public void revokeSession(String userId, String sessionId) {
        if (userId == null || userId.isBlank()) {
            throw new BadRequestException("User ID is required");
        }
        if (sessionId == null || sessionId.isBlank()) {
            throw new BadRequestException("Session ID is required");
        }
        int deleted = sessions.deleteById(userId, sessionId);
        log.info("Revoked user session [{}] for user [{}], deleted count: {}", sessionId, userId, deleted);
    }

    /** Is device ko chhod ke baaki sab sessions hatao. */
    public void revokeOtherSessions(String userId, String currentDeviceId) {
        if (userId == null || userId.isBlank()) {
            throw new BadRequestException("User ID is required");
        }
        if (currentDeviceId == null || currentDeviceId.isBlank()) {
            throw new BadRequestException("Device ID is required");
        }
        int deleted = sessions.deleteOthers(userId, currentDeviceId);
        log.info("Revoked {} other session(s) for user [{}] keeping device [{}]", deleted, userId, currentDeviceId);
    }

    /** Logout: allDevices = true to saare, warna sirf is device ka session. */
    public void logout(String userId, String deviceId, boolean allDevices) {
        if (userId == null || userId.isBlank()) {
            throw new BadRequestException("User ID is required");
        }
        if (allDevices) {
            sessions.deleteAll(userId);
            log.info("Logged out all devices for user [{}]", userId);
        } else {
            if (deviceId == null || deviceId.isBlank()) {
                throw new BadRequestException("Device ID is required");
            }
            sessions.delete(userId, deviceId);
            log.info("Logged out device [{}] for user [{}]", deviceId, userId);
        }
    }

    /** Sirf is device se logout. */
    public void logout(String userId, String deviceId) {
        logout(userId, deviceId, false);
    }
}
