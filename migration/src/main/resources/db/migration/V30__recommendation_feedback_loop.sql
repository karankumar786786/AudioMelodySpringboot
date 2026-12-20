-- ==============================================================================
-- Flyway Database Migration: V30__recommendation_feedback_loop.sql
-- Closed-loop recommendation observability & feedback tables (Phase 1):
--   1. recommendation_impressions: what was recommended (surface, position, seed, version, recommId)
--   2. recommendation_outcomes:    what the user did (play, skip, complete, like, dislike, reward)
--   3. recommendation_daily_metrics: daily pre-aggregated KPIs for eval & A/B testing
--   4. user_taste v2 columns:      artist_weights, skipped_artists, disliked_song_ids, audio_centroid
-- Additive & safe while older core is running.
-- ==============================================================================

CREATE TABLE IF NOT EXISTS recommendation_impressions (
    id                 BIGSERIAL PRIMARY KEY,
    request_id         VARCHAR(64) NOT NULL,
    user_id            VARCHAR(255),
    surface            VARCHAR(32) NOT NULL,
    algorithm_version  VARCHAR(32) NOT NULL,
    recomm_id          VARCHAR(128),
    seed_song_id       VARCHAR(255),
    item_id            VARCHAR(255) NOT NULL,
    item_type          VARCHAR(16) NOT NULL DEFAULT 'SONG',
    position           SMALLINT NOT NULL,
    source             VARCHAR(24) NOT NULL,
    score              REAL,
    score_breakdown    JSONB,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (request_id, item_id)
);

CREATE INDEX IF NOT EXISTS idx_rec_imp_user_time
    ON recommendation_impressions (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_rec_imp_surface_time
    ON recommendation_impressions (surface, algorithm_version, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_rec_imp_created
    ON recommendation_impressions (created_at);

CREATE TABLE IF NOT EXISTS recommendation_outcomes (
    id                 BIGSERIAL PRIMARY KEY,
    impression_id      BIGINT REFERENCES recommendation_impressions(id) ON DELETE CASCADE,
    request_id         VARCHAR(64) NOT NULL,
    user_id            VARCHAR(255),
    item_id            VARCHAR(255) NOT NULL,
    action             VARCHAR(24) NOT NULL,
    listened_ms        INTEGER,
    duration_ms        INTEGER,
    listened_ratio     REAL,
    skipped_at_ms      INTEGER,
    reward             REAL NOT NULL,
    occurred_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_rec_out_impression
    ON recommendation_outcomes (impression_id);
CREATE INDEX IF NOT EXISTS idx_rec_out_req_item
    ON recommendation_outcomes (request_id, item_id);
CREATE INDEX IF NOT EXISTS idx_rec_out_time
    ON recommendation_outcomes (occurred_at);

CREATE TABLE IF NOT EXISTS recommendation_daily_metrics (
    day                  DATE NOT NULL,
    surface              VARCHAR(32) NOT NULL,
    algorithm_version    VARCHAR(32) NOT NULL,
    source               VARCHAR(24) NOT NULL,
    impressions          BIGINT NOT NULL DEFAULT 0,
    plays                BIGINT NOT NULL DEFAULT 0,
    qualified_streams    BIGINT NOT NULL DEFAULT 0,
    completions          BIGINT NOT NULL DEFAULT 0,
    fast_skips_10s       BIGINT NOT NULL DEFAULT 0,
    likes                BIGINT NOT NULL DEFAULT 0,
    dislikes             BIGINT NOT NULL DEFAULT 0,
    shares               BIGINT NOT NULL DEFAULT 0,
    unique_items_shown   INTEGER NOT NULL DEFAULT 0,
    reward_sum           DOUBLE PRECISION NOT NULL DEFAULT 0,
    PRIMARY KEY (day, surface, algorithm_version, source)
);

-- Extend user_taste for richer long-term personalization (Phase 2 populates these)
ALTER TABLE user_taste
    ADD COLUMN IF NOT EXISTS artist_weights    JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD COLUMN IF NOT EXISTS skipped_artists   JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD COLUMN IF NOT EXISTS disliked_song_ids TEXT[] NOT NULL DEFAULT '{}',
    ADD COLUMN IF NOT EXISTS audio_centroid    JSONB NOT NULL DEFAULT '{}'::jsonb;
