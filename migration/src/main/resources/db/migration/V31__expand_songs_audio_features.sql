-- ==============================================================================
-- Flyway Database Migration: V31__expand_songs_audio_features.sql
-- Phase 2 recommendation upgrade: copy the remaining 7 audio features (see V7)
-- onto songs so coreEngine can score all 11 dimensions locally without extra
-- Recombee lookups or joins to jobs.
-- Additive & safe while older core is running.
-- ==============================================================================

ALTER TABLE songs ADD COLUMN IF NOT EXISTS acousticness     DOUBLE PRECISION;
ALTER TABLE songs ADD COLUMN IF NOT EXISTS instrumentalness DOUBLE PRECISION;
ALTER TABLE songs ADD COLUMN IF NOT EXISTS liveness         DOUBLE PRECISION;
ALTER TABLE songs ADD COLUMN IF NOT EXISTS speechiness      DOUBLE PRECISION;
ALTER TABLE songs ADD COLUMN IF NOT EXISTS loudness         DOUBLE PRECISION;
ALTER TABLE songs ADD COLUMN IF NOT EXISTS "key"            INTEGER;
ALTER TABLE songs ADD COLUMN IF NOT EXISTS mode             INTEGER;

-- Backfill from the most recent analysed job per song
UPDATE songs s
SET acousticness     = COALESCE(s.acousticness, j.acousticness),
    instrumentalness = COALESCE(s.instrumentalness, j.instrumentalness),
    liveness         = COALESCE(s.liveness, j.liveness),
    speechiness      = COALESCE(s.speechiness, j.speechiness),
    loudness         = COALESCE(s.loudness, j.loudness),
    "key"            = COALESCE(s."key", j."key"),
    mode             = COALESCE(s.mode, j.mode)
FROM (
    SELECT DISTINCT ON (song_id)
        song_id, acousticness, instrumentalness, liveness, speechiness, loudness, "key", mode
    FROM jobs
    WHERE acousticness IS NOT NULL
       OR instrumentalness IS NOT NULL
       OR liveness IS NOT NULL
       OR speechiness IS NOT NULL
       OR loudness IS NOT NULL
       OR "key" IS NOT NULL
       OR mode IS NOT NULL
    ORDER BY song_id, created_at DESC NULLS LAST
) j
WHERE j.song_id = s.id;
