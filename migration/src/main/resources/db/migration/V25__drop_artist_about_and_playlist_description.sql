-- ==============================================================================
-- Flyway Database Migration: V25__drop_artist_about_and_playlist_description.sql
-- Artist ka bio (artists.about) aur playlist ka description (playlists.description)
-- ab app me kahin nahi dikhte, isliye columns hata diye.
-- Dhyan do: ye data hamesha ke liye chala jaata hai. Production pe ye tabhi chalana
-- jab naya coreEngine deploy ho raha ho (purana coreEngine in columns ko padhta hai).
-- ==============================================================================

ALTER TABLE artists DROP COLUMN IF EXISTS about;
ALTER TABLE playlists DROP COLUMN IF EXISTS description;
