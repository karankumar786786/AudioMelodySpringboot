-- ==============================================================================
-- Flyway Database Migration: V24__artist_featured_at.sql
-- Admin chun sakta hai ki home page ke upar (hero) kaunsa artist dikhe.
-- featured_at NULL = feature nahi hai. Ek time pe ek hi artist featured rehta hai
-- (admin naya chune to purana NULL ho jaata hai). Koi featured na ho to hero
-- sabse zyada follow hone wala artist dikhata hai (pehle jaisa).
-- ==============================================================================

ALTER TABLE artists ADD COLUMN IF NOT EXISTS featured_at TIMESTAMP NULL;
