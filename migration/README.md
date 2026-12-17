# 🚀 Melody Database Migration Service (Flyway)

This standalone Spring Boot service is the **centralized source of truth** for all relational database migrations across the One Melody ecosystem, serving:
- **`coreEngine`** (Java / Spring Boot 4.1 streaming & recommendation API)
- **`admin`** (Python / Django Admin control plane & moderation)
- **`workers`** & **`audioProcessing`** (Media transcoding & event processors)

---

## 📁 Migration Structure

Flyway SQL scripts reside in:
```
migration/src/main/resources/db/migration/
```

Naming convention:
`V<Version>__<Description>.sql` (e.g., `V1__initial_schema.sql`, `V2__add_new_feature.sql`).

### Current Migrations:
- **`V1__initial_schema.sql`**:
  - `users` (Consumer accounts)
  - `admin_users` (Administrative & moderator accounts)
  - `artists` (Artist profiles & discography)
  - `jobs` (Ingestion & transcoding tracking)
  - `songs` (Audio tracks & metadata)
  - `playlists` (Curated playlists)
  - `playlist_songs` (Playlist-Song join table)
  - `user_playlists` (User personal playlists)
  - `user_playlist_songs` (User playlist tracks)
  - `user_saved_playlists` (Saved / bookmarked playlists)
  - `user_favourite_songs` (User liked songs)
  - `user_history` (Playback history; dropped in V27, history now lives on the device)
  - `user_search_history` (Search history)
  - `delete_jobs` (Multi-cloud cascade teardown jobs)
  - `pagination_metadata` (Entity counters; dropped in V29, counts are now COUNT queries cached in Redis)
- **`V2__add_total_songs_to_playlists.sql`**:
  - `playlists.total_songs` counter column
  - `user_playlists.total_songs` counter column
- **`V3__add_album_to_songs.sql`**:
  - `songs.album` attribute and index
  - `jobs.album` pipeline attribute
- **`V4__add_artist_metadata_and_follow_events.sql`**:
  - `artist_metadata` (Stores follower counts and timestamps)
  - `artist_follow_events` (Audit log for follow/unfollow events with user & artist tracking)
- **`V5__add_sessions_and_song_metadata.sql`**:
  - `sessions` (Multi-device refresh tokens and user sessions; dropped in V28, sessions now live in Redis)
  - `song_metadata` (Stream tracking counters and timestamps)
- **`V28__drop_auth_state_tables.sql`**:
  - Drops `user_otps`, `admin_otps`, `revoked_tokens`, `rotated_refresh_tokens`, `admin_sessions`,
    `admin_refresh_sessions`, `sessions` and `user_progress`. That state now lives in Redis (`state:*` keys).
- **`V29__drop_pagination_metadata.sql`**:
  - Drops `pagination_metadata`. Run it only after the core that no longer reads it is live.

---

## 🛠️ How to Run Migrations

### 1. Run via Spring Boot CLI (Recommended)
Automatically connects using `.env` or system environment variables, runs all pending migrations, and prints a structured migration audit report:

```bash
cd migration
./mvnw spring-boot:run
```

### 2. Run via Flyway Maven Plugin
Executes migrations directly without starting the Spring application context:

```bash
cd migration
./mvnw flyway:migrate
```

### 3. Check Migration Status & History
View applied, pending, and current schema version:

```bash
cd migration
./mvnw flyway:info
```

### 4. Validate or Repair Migrations
Check checksums or repair baseline after manual interventions:

```bash
cd migration
./mvnw flyway:validate
./mvnw flyway:repair
```

---

## ⚙️ Environment Variables

The migration service automatically loads from `../coreEngine/.env` or `.env`. You can also supply them explicitly:

| Variable | Default | Description |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/melody` | JDBC connection string |
| `DB_USER` | `postgres` | Database user |
| `DB_PASSWORD` | `postgres` | Database password |

Example with custom credentials:
```bash
DB_URL="jdbc:postgresql://postgres.example.com:5432/melody" \
DB_USER="melody_admin" \
DB_PASSWORD="secret_password" \
./mvnw spring-boot:run
```
