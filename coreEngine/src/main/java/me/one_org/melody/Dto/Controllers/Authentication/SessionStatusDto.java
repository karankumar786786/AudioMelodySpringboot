package me.one_org.melody.Dto.Controllers.Authentication;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Website ke liye: user logged-in hai ya nahi (cookie check karke).
 * JSON field ka naam "isAuthenticated" hai (bina @JsonProperty ke Jackson "authenticated" bana deta).
 */
public record SessionStatusDto(
    String userId,
    String email,
    String userName,
    @JsonProperty("isAuthenticated")
    boolean isAuthenticated
) {
    public static SessionStatusDto unauthenticated() {
        return new SessionStatusDto(null, null, null, false);
    }

    public static SessionStatusDto authenticated(String userId, String email, String userName) {
        return new SessionStatusDto(userId, email, userName, true);
    }
}
