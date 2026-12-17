-- ==============================================================================
-- Flyway Database Migration: V27__drop_user_history.sql
-- Listening history no longer lives in Postgres: raw plays are in the private
-- lake bucket, recently played is on the device, and recommendations read
-- user_taste. Run this only AFTER the core that stopped writing user_history is
-- live (the old ActivityConsumer inserts into it). Export the table to the lake
-- bucket first if you want to keep the old rows.
-- ==============================================================================

DROP TABLE IF EXISTS user_history;

-- Per-user history counts that only user_history pagination used.
DELETE FROM pagination_metadata WHERE entity_name LIKE 'UserHistory\_%';
