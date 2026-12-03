package me.one_org.melody.Events;

import java.util.List;

/**
 * User activity ke events (data holder records): follow, favourite, playlist, onboarding, register.
 * Services inhe publishEvent() se bhejti hain; OutboxEventBridge inhe outbox row (-> Kafka) me badalta hai.
 */
public final class TelemetryEvents {

    private TelemetryEvents() {}

    public record ArtistFollowEvent(String userId, String artistId) {}

    public record ArtistUnfollowEvent(String userId, String artistId) {}

    public record SongFavouriteEvent(String userId, String songId, boolean isAdd) {}

    public record PlaylistSongEvent(String userId, String songId, boolean isAdd) {}

    public record OnboardingSeededEvent(String userId, List<String> followedArtistIds) {}

    public record UserRegisteredEvent(String userId) {}
}
