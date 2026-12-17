-- ==============================================================================
-- Flyway Database Migration: V29__drop_pagination_metadata.sql
-- List counts are now COUNT queries on the source tables, cached in Redis for
-- five minutes. Run this only AFTER the core without the counter table is live:
-- older builds still read and update pagination_metadata on every list call.
-- ==============================================================================

DROP TABLE IF EXISTS pagination_metadata;
