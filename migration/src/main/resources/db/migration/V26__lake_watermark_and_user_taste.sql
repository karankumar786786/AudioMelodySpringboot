-- ==============================================================================
-- Flyway Database Migration: V26__lake_watermark_and_user_taste.sql
-- Activity data lake (docs/activity-lake-plan.md). Raw listening events live in
-- the private `one-melody-lake` bucket; an hourly job adds them to the totals.
-- Additive: safe to run while the old core is still running.
-- ==============================================================================

-- Highest Kafka offset per activity.v1 partition already added to the totals.
-- Updated in the same transaction as the totals, so a re-run never counts twice.
CREATE TABLE IF NOT EXISTS lake_watermark (
    kafka_partition  INTEGER PRIMARY KEY,
    last_offset      BIGINT NOT NULL,
    last_key         TEXT,                 -- newest lake file read; the next run lists from the day before it
    updated_at       TIMESTAMP NOT NULL DEFAULT now()
);

-- One small row per listener: what they have been into lately. Replaces reading
-- user_history for recommendations and mood radio.
CREATE TABLE IF NOT EXISTS user_taste (
    user_id          VARCHAR(255) PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    genre_weights    JSONB NOT NULL DEFAULT '{}'::jsonb,   -- genre -> weight, decays over time
    recent_song_ids  TEXT[] NOT NULL DEFAULT '{}',         -- newest first, at most 50, no repeats
    seed_song_id     VARCHAR(255),                          -- most fully played recent song (the "vibe")
    updated_at       TIMESTAMP NOT NULL DEFAULT now()
);
