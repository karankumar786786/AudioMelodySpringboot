-- ==============================================================================
-- Flyway Database Migration: V22__app_auth_state_tables.sql
-- App login ki state Redis se Postgres me (Redis ab sirf cache): OTPs, logout ki token blacklist,
-- rotate hue refresh tokens ka grace record, aur "jahan chhoda tha wahan se" playback progress.
-- Tokens / OTPs kabhi seedhe nahi, sirf SHA-256 hash (hex) save hote hain.
-- ==============================================================================

CREATE TABLE IF NOT EXISTS user_otps (
    email           VARCHAR(255) PRIMARY KEY,
    otp_hash        VARCHAR(64)  NOT NULL,
    user_name       VARCHAR(255),
    purpose         VARCHAR(32)  NOT NULL,
    failed_attempts INTEGER      NOT NULL DEFAULT 0,
    expires_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_user_otps_expires ON user_otps (expires_at);

CREATE TABLE IF NOT EXISTS revoked_tokens (
    jti        VARCHAR(255) PRIMARY KEY,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_revoked_tokens_expires ON revoked_tokens (expires_at);

CREATE TABLE IF NOT EXISTS rotated_refresh_tokens (
    token_hash VARCHAR(64)  PRIMARY KEY,
    session_id VARCHAR(255) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_rotated_refresh_tokens_expires ON rotated_refresh_tokens (expires_at);

CREATE TABLE IF NOT EXISTS user_progress (
    user_id          VARCHAR(255) PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    song_id          VARCHAR(255) NOT NULL,
    current_time_sec DOUBLE PRECISION NOT NULL DEFAULT 0,
    duration_sec     DOUBLE PRECISION NOT NULL DEFAULT 0,
    progress_percent DOUBLE PRECISION NOT NULL DEFAULT 0,
    context_type     VARCHAR(64),
    context_id       VARCHAR(255),
    updated_at       TIMESTAMP WITHOUT TIME ZONE NOT NULL
);
