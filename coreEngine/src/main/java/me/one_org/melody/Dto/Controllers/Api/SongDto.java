package me.one_org.melody.Dto.Controllers.Api;

import java.time.LocalDateTime;
import me.one_org.melody.Entity.Song;
import me.one_org.melody.Enums.StatusEnum;
import me.one_org.melody.Recommendation.AudioProfile;

/**
 * API response me ek gaana - Song entity ki saari zaroori fields + streams count aur all 11 audio features.
 */
public record SongDto(
    String id,
    String title,
    String artistName,
    Integer duration,
    String songKey,
    String imageKey,
    String videoKey,
    String fullVideoKey,
    Integer previewStartTime,
    Integer previewEndTime,
    Boolean isFeatured,
    String language,
    String genre,
    String album,
    String country,
    String lrclibId,
    StatusEnum status,
    String jobId,
    Long totalStreams,
    LocalDateTime createdAt,
    Double tempo,
    Double energy,
    Double valence,
    Double danceability,
    Double acousticness,
    Double instrumentalness,
    Double liveness,
    Double speechiness,
    Double loudness,
    Integer key,
    Integer mode
) {
    /** Backward-compatible 24-arg constructor (extended 7 audio features = null). */
    public SongDto(
        String id, String title, String artistName, Integer duration, String songKey, String imageKey,
        String videoKey, String fullVideoKey, Integer previewStartTime, Integer previewEndTime,
        Boolean isFeatured, String language, String genre, String album, String country, String lrclibId,
        StatusEnum status, String jobId, Long totalStreams, LocalDateTime createdAt,
        Double tempo, Double energy, Double valence, Double danceability
    ) {
        this(id, title, artistName, duration, songKey, imageKey, videoKey, fullVideoKey,
             previewStartTime, previewEndTime, isFeatured, language, genre, album, country, lrclibId,
             status, jobId, totalStreams, createdAt, tempo, energy, valence, danceability,
             null, null, null, null, null, null, null);
    }

    /** Shortcut constructor: audio features ke bina (wo null rahenge). */
    public SongDto(
        String id, String title, String artistName, Integer duration, String songKey, String imageKey,
        String videoKey, String fullVideoKey, Integer previewStartTime, Integer previewEndTime,
        Boolean isFeatured, String language, String genre, String album, String country, String lrclibId,
        StatusEnum status, String jobId, Long totalStreams, LocalDateTime createdAt
    ) {
        this(id, title, artistName, duration, songKey, imageKey, videoKey, fullVideoKey,
             previewStartTime, previewEndTime, isFeatured, language, genre, album, country, lrclibId,
             status, jobId, totalStreams, createdAt, null, null, null, null);
    }

    /** Shortcut constructor: jobId aur audio features ke bina. */
    public SongDto(
        String id, String title, String artistName, Integer duration, String songKey, String imageKey,
        String videoKey, String fullVideoKey, Integer previewStartTime, Integer previewEndTime,
        Boolean isFeatured, String language, String genre, String album, String country, String lrclibId,
        StatusEnum status, Long totalStreams, LocalDateTime createdAt
    ) {
        this(id, title, artistName, duration, songKey, imageKey, videoKey, fullVideoKey,
             previewStartTime, previewEndTime, isFeatured, language, genre, album, country, lrclibId,
             status, null, totalStreams, createdAt);
    }

    /** Kam se kam ek audio feature pata hai to true. */
    public boolean hasAudioFeatures() {
        return tempo != null || energy != null || valence != null || danceability != null
                || acousticness != null || instrumentalness != null || liveness != null
                || speechiness != null || loudness != null || key != null || mode != null;
    }

    /** Isi DTO ki copy, bas 4 core audio features naye wale (extended preserve hote hain). */
    public SongDto withAudioFeatures(Double tempo, Double energy, Double valence, Double danceability) {
        return new SongDto(id, title, artistName, duration, songKey, imageKey, videoKey, fullVideoKey,
                previewStartTime, previewEndTime, isFeatured, language, genre, album, country, lrclibId,
                status, jobId, totalStreams, createdAt,
                tempo, energy, valence, danceability,
                acousticness, instrumentalness, liveness, speechiness, loudness, key, mode);
    }

    /** Isi DTO ki copy, poora 11-feature AudioProfile lagake. */
    public SongDto withAudioFeatures(AudioProfile audio) {
        if (audio == null) return this;
        return new SongDto(id, title, artistName, duration, songKey, imageKey, videoKey, fullVideoKey,
                previewStartTime, previewEndTime, isFeatured, language, genre, album, country, lrclibId,
                status, jobId, totalStreams, createdAt,
                audio.tempo(), audio.energy(), audio.valence(), audio.danceability(),
                audio.acousticness(), audio.instrumentalness(), audio.liveness(),
                audio.speechiness(), audio.loudness(), audio.key(), audio.mode());
    }

    /** Song entity se DTO banata hai. Streams count metadata se, country na ho to "India". */
    public static SongDto fromEntity(Song song) {
        if (song == null) return null;
        Long streams = song.getSongMetadata() != null ? song.getSongMetadata().getTotalStreams() : 0L;
        return new SongDto(
            song.getId(),
            song.getTitle(),
            song.getArtistName(),
            song.getDuration(),
            song.getSongKey(),
            song.getImageKey(),
            song.getVideoKey(),
            song.getFullVideoKey(),
            song.getPreviewStartTime(),
            song.getPreviewEndTime(),
            song.getIsFeatured(),
            song.getLanguage(),
            song.getGenre(),
            song.getAlbum(),
            song.getCountry() != null ? song.getCountry() : "India",
            song.getLrclibId(),
            song.getStatus(),
            song.getJobId(),
            streams,
            song.getCreatedAt(),
            song.getTempo(),
            song.getEnergy(),
            song.getValence(),
            song.getDanceability(),
            song.getAcousticness(),
            song.getInstrumentalness(),
            song.getLiveness(),
            song.getSpeechiness(),
            song.getLoudness(),
            song.getKey(),
            song.getMode()
        );
    }
}
