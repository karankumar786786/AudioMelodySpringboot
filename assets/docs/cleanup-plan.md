# Cleanup plan: Redis for short-lived state, Valkey everywhere, lean Infisical

Status: proposed (2026-12-17). Nothing below is done yet.

## Why

- Redis was moved to "cache only" because Upstash bills per command. Prod still points at Upstash (`tolerant-zeb…upstash.io`), while dev already uses Aiven Valkey. Valkey on Aiven is a flat-price server, so the per-command reason is gone.
- So login state that only lives for minutes or days sits in Postgres tables, with three cleanup cron jobs to delete expired rows. Redis TTLs do that for free.
- Infisical still holds keys for services and features that are gone (Upstash REST, OpenTelemetry, the old Redis queues, the Django admin seed).

## Step 1: docs

- `git mv docs/activity-lake-plan.md assets/docs/` and fix the links to it (README, the PR text in git history stays as is).
- Delete `migration/HELP.md` (Spring Initializr boilerplate).
- Delete the empty `docs/` folder.

## Step 2: one Redis, Aiven Valkey

- Prod `/core`: point `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` at the Aiven Valkey service (same one dev uses, like Postgres and Kafka), `REDIS_SSL_ENABLED=true`. Restart core.
- After a day without errors: delete the Upstash database (you, in the Upstash console).
- Replace every "Upstash" mention:
  - README (intro, stack table, two mermaid nodes, the "Redis command volume" story, tech table, prerequisites)
  - `assets/diagrams/01-system-architecture.svg`, `02-core-api.svg`
  - `assets/docs/architecture/gen/template.html`
  - `coreEngine/.env.example`, `docker-compose.yml` comment, `infra/environments/hosting/vercel.tf` comment
  - Code comments that justify throttling with "Upstash charges per command": `audioProcessing/index.ts`, `audioApp/src/service/player/progressReporter.ts`, `adminFrontend/src/lib/queries/jobs.ts`. The throttles stay (they are still sensible); the reason changes.

## Step 3: short-lived auth state back to Redis

| Postgres table (prod rows) | Redis key | TTL | Replaces |
|---|---|---|---|
| `user_otps` (0) | `otp:user:{email}` hash: otp hash, purpose, name, attempts | 10 min | `OtpStore` |
| `admin_otps` (1) | `otp:admin:{email}` hash, plus `otp:admin:temp:{tempHash}` → email | 10 min | `AdminAuthService` OTP part |
| `revoked_tokens` (0) | `revoked:{jti}` | token's remaining life | `TokenBlacklistService` (drops its 60 s in-memory cache) |
| `rotated_refresh_tokens` (10) | `rotated:{tokenHash}` → session id | grace window | `RotatedTokenStore` |
| `admin_sessions` (2) | `admin:sess:{tokenHash}` hash, plus set `admin:sessions:{adminId}` for the session list | 7 d, slid on each request | `AdminAuthService` |
| `admin_refresh_sessions` (2) | `admin:refresh:{tokenHash}` | 30 d | `AdminAuthService` |
| `sessions` (6, user devices) | `sess:{tokenHash}` hash: user, device, telemetry; set `user:sessions:{userId}` | refresh lifetime | `UserSessionService` |
| `user_progress` (1) | `progress:{userId}` hash | 30 d | `UserProgressApiService` |

What this fixes on top of the cleanup:

- **Raw refresh tokens in the DB.** `sessions.refresh_token` stores the token itself and is looked up by value (`SessionRepository.findByRefreshToken`). Anyone with a DB read gets working logins. The Redis key uses the SHA-256 hash, like the newer tables already do.
- **Logout lag and fail-open.** The blacklist caches "not revoked" for 60 s per server, so a logout can take a minute to apply on another instance, and if Postgres is down every token counts as valid. A Redis lookup is cheap enough to do on every request without the cache.
- **Three cleanup jobs go away:** `AuthStateCleanup` (hourly), `SessionCleanupService` (03:00), and the 03:17 cron in `AdminAuthService`.

Rollout:

1. Code reads and writes Redis only. Everyone signs in once more after the deploy (6 user sessions, 2 admin sessions; not worth a copy script).
2. V28 drops the eight tables after the new core has run for a day (same pattern as V27).
3. Tests: the auth ITs switch from Postgres to a Testcontainers Valkey.

Trade-off: if Valkey loses its data, everyone is logged out. Aiven Valkey keeps snapshots, and a lost login is the right failure for session data (unlike plays or playlists, which stay in Postgres).

## Step 4: Infisical, keep only what a service reads

Delete (checked against code, Dockerfiles, Spring relaxed binding and Terraform before each delete):

| Folder | Keys |
|---|---|
| all of `/core`, `/processing`, `/web`, `/admin` (dev and prod) | `UPSTASH_REDIS_REST_URL`, `UPSTASH_REDIS_REST_TOKEN` |
| `/core` | `ADMIN_EMAIL`, `ADMIN_ID`, `ADMIN_NAME` (old Django seed), `IMAGEKIT_PUBLIC_KEY`, `IMAGEKIT_URL_ENDPOINT` (core only reads `IMAGEKIT_PRIVATE_KEY`), `REDIS_AUDIO_PROCESSING_QUEUE`, `REDIS_MAIL_QUEUE`, prod `OTEL_*` (6) |
| `/processing` | `CANCEL_EVENT_QUEUE`, `DELETE_EVENT_QUEUE`, `JOB_PROCESSING_QUEUE`, `QUEUE_EMPTY_DELAY_MS`, `QUEUE_POLL_TIMEOUT_SECS`, `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD`, `REDIS_SSL_ENABLED` (processing no longer talks to Redis), prod `OTEL_*` (2) |

Also: update `infra/SECRETS.md` to list exactly what is left, and trim the four `.env.example` files to the same names (or delete them, since Infisical is the source).

## Step 5: other small mistakes found

1. `audioFrontend` and `audioApp` each have both `bun.lock` and `package-lock.json`. Keep `bun.lock` and delete `package-lock.json`, after checking Vercel's install command.
2. `infra/observability/` (Grafana/Prometheus alerts) describes telemetry that was removed. Delete it; git history has it for when telemetry comes back.
3. `pagination_metadata` is a counts cache kept in Postgres (95 rows, ~127 code references, updated on every write). The tables are small enough for `COUNT(*)`, cached in Redis for a minute. This is bigger than the rest, so it's a separate PR.
4. No test started Spring with optional features turned on, which is how the LakeArchiver startup loop reached prod. Add one boot test with prod-like flags (archiver on, consumers on, Kafka containers not started).
5. `assets/diagrams/04-kafka-pipeline.svg` still draws the old "after 3 retries → DLQ" arrow.

## Step 6: clean the tables out of the DB

Every table in prod is still read by some code today (checked 2026-12-17), so nothing can be dropped before the code moves. After steps 3 and 5.3 are live for a day:

| Migration | Drops |
|---|---|
| V28 | `user_otps`, `admin_otps`, `revoked_tokens`, `rotated_refresh_tokens`, `sessions`, `admin_sessions`, `admin_refresh_sessions`, `user_progress` |
| V29 | `pagination_metadata` |

Same pattern as V27: back up each table to `one-melody-one-org-lake/archive/<table>/` first (except the token tables, which only hold hashes that expire anyway), check that no new rows arrived since the backup, then drop.

Already done: `user_history` (V27, backed up to `archive/user_history/`).

## Order

Each step is its own PR into `main-simple`:

1. Docs move and boilerplate cleanup.
2. Prod Redis to Valkey, then the text changes.
3. Auth state to Redis, then V28 later.
4. Infisical cleanup.
5. Lockfiles, observability folder, boot test, SVG.
6. `pagination_metadata` (separate PR).
7. V28 and V29 table drops, a day after 3 and 6 are live.
