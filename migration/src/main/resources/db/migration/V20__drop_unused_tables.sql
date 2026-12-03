-- ==============================================================================
-- Flyway Database Migration: V20__drop_unused_tables.sql
-- Jo tables ab koi service nahi padhti, unhe hatao (fresh infra, koi legacy support nahi):
--   user_shorts_likes  - purane canvas shorts ke likes; ab shorts + short_likes (V18) hain
--   song_stats         - song_metadata.total_streams hi asli counter hai
--   song_daily_stats   - song_listen_daily (V19) iska bada roop hai
--   artist_stats       - artist_metadata.followers_count hi asli counter hai
--   listening_sessions - kisi ne nahi padha; raw events S3 data lake me hain
-- Isse sirf naya code deploy hone ke BAAD chalao (purana core image user_shorts_likes
-- ki entity validate karta hai).
-- ==============================================================================

DROP TABLE IF EXISTS user_shorts_likes;
DROP TABLE IF EXISTS song_stats;
DROP TABLE IF EXISTS song_daily_stats;
DROP TABLE IF EXISTS artist_stats;
DROP TABLE IF EXISTS listening_sessions;
