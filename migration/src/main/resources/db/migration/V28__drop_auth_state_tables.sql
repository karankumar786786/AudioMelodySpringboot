-- ==============================================================================
-- Flyway Database Migration: V28__drop_auth_state_tables.sql
-- OTPs, user/admin sessions, refresh-token rotation, revoked tokens and the
-- "resume where you left off" position now live in Redis (Aiven Valkey) under
-- state:* keys with their own TTLs. Nothing reads or writes these tables since
-- the Redis auth-state release (PR #71). They only ever held short-lived state,
-- so they are dropped without an export.
-- ==============================================================================

DROP TABLE IF EXISTS user_otps;
DROP TABLE IF EXISTS admin_otps;
DROP TABLE IF EXISTS revoked_tokens;
DROP TABLE IF EXISTS rotated_refresh_tokens;
DROP TABLE IF EXISTS admin_refresh_sessions;
DROP TABLE IF EXISTS admin_sessions;
DROP TABLE IF EXISTS sessions;
DROP TABLE IF EXISTS user_progress;
