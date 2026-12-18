# Plan: activity events go to the bucket, Postgres gets hourly totals

Status: proposed (2026-12-17). Nothing here is built yet.

## Goal

Think like Spotify:

- **Raw listening events live in object storage** (Neon bucket). That's the source of truth for
  analytics and the future recommender. Heavy reads never touch Postgres.
- **Postgres only holds processed results**, written **once an hour** in one batch. Play counts and
  admin charts may be up to about an hour old.
- **Recently played lives on the device** (web localStorage, mobile app storage). There is no
  server-side listening-history API.

## Today vs. target

```
TODAY
 app ─► core API ─► Kafka activity.v1 ─► ActivityConsumer (every 5s)
                                          ├─► Postgres: user_history (1 row per play),
                                          │   song_metadata.total_streams, song_listen_daily,
                                          │   song_quality_daily, song_timeline
                                          ├─► Recombee (ratings, views, bookmarks, totalStreams)
                                          └─► Algolia (searchCount, totalStreams)

TARGET
 app ─► core API ─► Kafka activity.v1 ─► LakeArchiver (group "melody-archive", flush every 5 min)
   │                                       └─► bucket: lake/activity/date=…/hour=…/p{P}-{firstOffset}.jsonl.gz
   │
   │   Inngest cron "5 * * * *" (processing) ─► POST core /internal/lake/aggregate
   │                                       └─► HourlyAggregator in core:
   │                                            read new files ─► totals ─► one Postgres transaction
   │                                            ├─► song_metadata.total_streams, *_daily, song_timeline
   │                                            ├─► user_taste (small per-user profile, replaces history reads)
   │                                            ├─► lake_watermark (last Kafka offset per partition)
   │                                            └─► Recombee + Algolia sync (moved here from the consumer)
   │
   └─► recently played: stored on the device only
```

## Key design decisions

1. **One Kafka consumer, the archiver.** It replaces `ActivityConsumer`. Kafka is the buffer: if the
   bucket is slow or core is asleep (Render free plan), events wait in the topic and are archived later.
   The archiver commits Kafka offsets **only after** the file upload succeeds, so a crash re-reads and
   nothing is lost.

2. **Raw format: gzipped JSON Lines, not Parquet.** Both runtimes are Alpine (musl), where Parquet and
   DuckDB native libraries are risky, and Parquet-in-Java pulls in Hadoop. JSON Lines + gzip is plain
   Java, small, and DuckDB and pandas read it directly from S3. The Python recommender can turn it into
   Parquet later if needed.
   Every line carries `event_id`, `type`, `event_time`, the **Kafka partition and offset**, and the
   event fields.

3. **Files are named by ingest hour; rows keep their event time.** `date=/hour=` is when the archiver
   wrote the file (so the hourly job knows where new files are). Daily stats use each event's own
   `event_time`, so a late event still counts on the right day.

4. **Exactly-once totals via a Kafka-offset watermark.** The hourly job **adds** to the totals, but in
   the **same Postgres transaction** it records the highest Kafka offset it processed per partition
   (`lake_watermark`). Each run skips records at or below the watermark. Re-runs, retries, overlapping
   files after an archiver crash, and running twice in one hour cannot double-count.
   (This replaces the dedupe that `user_history`'s `ON CONFLICT (id)` does today.)

5. **The hourly trigger comes from outside core.** Core sleeps after 15 idle minutes, so a Spring
   `@Scheduled` job wouldn't fire. An **Inngest cron in processing** calls core over HTTP (with the
   existing app API key), which also wakes core. If a run is missed, the next one picks up everything
   after the watermark.

6. **Reuse the existing aggregation code.** `SongAnalytics`, `QualifiedStream` and `SyncPlan` already
   turn events into totals. The hourly job feeds file rows through the same code instead of rewriting
   the rules for qualified streams, completions and skips.

7. **`user_taste` replaces history reads on the server.** `MoodRadioService` and
   `RecommendationApiService` read `user_history` for a user's recent vibe. The hourly job instead
   keeps one small row per active user (top genres and artists over the last 30 days). That's processed
   data, so it belongs in Postgres.

## Status

Step 1 is merged (PR 66). Steps 2–6 are coded on `feat/lake-hourly` and ship together. How the code
differs from the plan below:

- **No dry-run mode.** On its first run the aggregator seeds `lake_watermark` from the offsets the old
  `melody-activity` group committed (minus one), and refuses to run while that group still has members.
  Integration tests against real Postgres cover the seed, re-runs, re-written files and deleted songs.
- **Endpoint:** `POST /webhook/lake/aggregate` with the `X-API-KEY` header (the admin/webhook chain),
  not `/internal/...`. Each run handles at most 500 files and returns `more: true` when a backlog is
  left; the Inngest function loops up to 6 rounds.
- **`user_taste`** holds `genre_weights` (decayed 0.99 per hour, play weight by how much was heard),
  `recent_song_ids` (newest 50) and `seed_song_id`, not `top_genres` / `top_artists`.
- **Trending** (`SongsRepository`) now ranks from `song_listen_daily`:
  `plays * 50 + completions * 100 + qualified_streams * 200`. It no longer counts distinct listeners.
- **Admin analytics:** "Listeners" and "Avg listened" show "–", because daily totals carry no user.
- **Retries:** an app retry repeats the `event_id` at a new offset. The aggregator counts it once
  within a run; a retry that straddles two hourly runs counts twice.

## Deploy order

1. Aiven console: raise `activity.v1` retention to 7 days.
2. Run Flyway **V26 only** (additive: `lake_watermark`, `user_taste`) before the new core goes live:
   `cd migration && infisical run --env=prod --path=/core -- ./mvnw spring-boot:run -Dspring-boot.run.arguments=--spring.flyway.target=26`.
   Core does not run Flyway itself, so nothing migrates on deploy.
3. Deploy core and processing together (manual Render deploys while the Vercel check blocks
   `checksPass`). The new core has no `melody-activity` consumer, so that group goes empty.
4. Set `LAKE_ARCHIVER_ENABLED=true` in prod `/core`, sync the Inngest app so `lake-hourly` registers,
   and trigger one run by hand. Do this the same day: Kafka forgets an empty group's offsets after
   about 7 days, and without them the first run would count the whole lake again.
5. Ship web and mobile (recently played now lives on the device; the old history endpoints are gone).
6. Once the first runs look right, run the migration app again without a target to apply **V27**
   (drops `user_history`). Export the table to the bucket
   first if you want to keep it.

## Steps (small PRs into `main-simple`)

### 0. Prep (no code)
- Check `activity.v1` retention on Aiven and set it to **at least 7 days**. That's how long the archiver
  can be down without losing data.
- Files go under `lake/activity/` in their own **private** bucket, `one-melody-one-org-lake` (Terraform,
  `infra/environments/s3`). Not the production bucket: that one is public-read, and these files are
  user listening history. Dev shares Kafka with prod, so dev runs with `LAKE_ARCHIVER_ENABLED=false`.

### 1. Archiver, running alongside (no behaviour change)
- New `Lake/LakeArchiver.java`: `@KafkaListener` on `activity.v1`, group `melody-archive`. It buffers
  events, and every 5 minutes, every 5,000 events, or on shutdown writes one `.jsonl.gz` per partition
  using the existing S3 client, then commits offsets.
- The current `ActivityConsumer` keeps running, so both groups read every event.
- Tests: file name from partition + first offset; offsets are committed only after the upload; a
  failed upload leaves offsets alone.
- Done when files appear in the bucket and their line count matches Kafka's.

### 2. Hourly aggregator, dry run
- Flyway migration: `lake_watermark (partition int primary key, last_offset bigint)`.
- `Lake/HourlyAggregator.java` and `POST /internal/lake/aggregate` (app API key, idempotent, one run at
  a time via a Postgres advisory lock).
- Inngest function `lake-hourly` in processing, cron `5 * * * *`, which calls that endpoint.
- Flag `LAKE_AGGREGATION_MODE=dry-run`: compute totals and **log** them next to what
  `ActivityConsumer` wrote for the same window. No writes.
- Done when an hour of dry-run numbers matches the live tables.

### 3. Cutover
- Set the watermark to the offsets `melody-activity` has committed at that moment, so nothing is counted
  twice or missed.
- Remove `ActivityConsumer` (and its batch factory) and switch `LAKE_AGGREGATION_MODE=write`.
- Recombee and Algolia sync move into the hourly job (totals are sent as absolute values, so re-sends
  are harmless).
- Done when Postgres writes from activity happen once an hour and admin charts still fill in.

### 4. Recently played on the device
- Web (`audioFrontend`): a small store in localStorage, the last 50 plays, written when a play starts.
  The `/history` page and the home "recently played" section read it.
- Mobile (`audioApp`): the same with app storage.
- Recent **searches** stay as they are (`/api/user/history/search*`). They're out of scope.

### 5. `user_taste` instead of `user_history`
- Migration `user_taste (user_id pk, top_genres, top_artists, updated_at)`, filled by the hourly job.
- `MoodRadioService` and `RecommendationApiService` read `user_taste`. The Recombee-first order stays.
- Admin `AnalyticsService` falls back to `song_listen_daily` where it read `user_history`.

### 6. Remove `user_history`
- Delete `GET /api/user/history` and `/recent`, the `UserHistory` entity and repository, and the
  `SongsRepository` delete query. A Flyway migration drops the table.
- Update the README and the architecture docs.

## Trade-offs we accept

- Play counts, admin charts, Recombee and Algolia are **up to about an hour old**.
- Recently played **doesn't sync across devices**. If wanted later: keep the last 50 per user in Redis
  (Upstash), with no Postgres load.
- Old raw files are kept forever for now (they're cheap). Revisit when the bucket grows.

## Later: the recommender

The Python service reads `lake/activity/**` straight from the bucket (DuckDB or pandas over S3),
trains every hour or night, and writes only finished results (top songs per user) to Postgres or
Redis. It never queries the live tables.

## Good pieces to write yourself

- The **watermark skip** in step 2: given file rows with `(partition, offset)` and the stored
  watermark, decide which rows to count and which new watermark to save in the same transaction.
- The **`user_taste` query** in step 5: which signals (plays, completions, skips, favourites) to weigh,
  and over what window.
