package me.oneorg.melody.events;

/**
 * Saare Kafka topic naam ek jagah. infra/kafka/topics.yaml se match hone chahiye.
 * Schema me breaking change ho to naya topic (.v2) banao, .v1 ko kabhi edit mat karo.
 */
public final class Topics {

    private Topics() {}

    // Telemetry: core API seedha Kafka pe bhejta hai.
    public static final String PLAY = "listening.play.v1";
    public static final String SKIP = "listening.skip.v1";
    public static final String SEARCH_INTERACTION = "search.interaction.v1";
    public static final String QUEUE_CHANGE = "queue.change.v1";
    public static final String FEEDBACK = "engagement.feedback.v1";

    // State changes: pehle Postgres (outbox) me save, phir outboxRelay publish karta hai.
    public static final String FAVOURITE = "engagement.favourite.v1";
    public static final String PLAYLIST_SONG = "engagement.playlist-song.v1";
    public static final String ARTIST_FOLLOW = "social.artist-follow.v1";
    public static final String USER_LIFECYCLE = "user.lifecycle.v1";
    public static final String CATALOG_SONG = "catalog.song.v1";
    public static final String EMAIL = "notification.email.v1";

    // Stream services (streams/) inhe banati hain.
    public static final String EMAIL_RETRY = "notification.email.retry.v1";
    public static final String DLQ = "pipeline.dlq.v1";

    // Song analytics (streams/ ka analytics profile).
    public static final String ANALYTICS_SONG_TIMELINE = "analytics.song-timeline.v1";
    public static final String ANALYTICS_SONG_DAILY = "analytics.song-daily.v1";
    public static final String ANALYTICS_SONG_QUALITY = "analytics.song-quality.v1";

    /** Commit ke baad outboxRelay ko simple string wala "jaago" signal; Avro nahi, aur koi aur isko nahi padhta. */
    public static final String OUTBOX_WAKEUP = "outbox.wakeup.v1";

    // --- Simplified layout (Aiven, 3 topics) ---
    // Saare user activity events ek hi topic pe; kaunsa event hai wo header (EVENT_TYPE_HEADER) aur
    // Avro record type batata hai (TopicRecordNameStrategy). Upar wale naam ab "event type" hain.
    public static final String ACTIVITY = "activity.v1";
    /** Record header jisme logical event naam (jaise listening.play.v1) jaata hai. */
    public static final String EVENT_TYPE_HEADER = "event-type";

    /** Kya ye event type naye layout me publish hota hai? catalog.song / user.lifecycle jaise retired types nahi. */
    public static boolean isPublished(String eventType) {
        return EMAIL.equals(eventType) || ACTIVITY.equals(physical(eventType));
    }

    /** Logical event naam -> asli Kafka topic. Activity wale sab ACTIVITY pe, baaki jaise ke taise. */
    public static String physical(String eventType) {
        return switch (eventType) {
            case PLAY, SKIP, SEARCH_INTERACTION, QUEUE_CHANGE, FEEDBACK,
                 FAVOURITE, PLAYLIST_SONG, ARTIST_FOLLOW -> ACTIVITY;
            default -> eventType;
        };
    }
}
