<div align="center">

# 🎵 One Melody

**A full-stack music streaming platform, built end to end by one developer:**
mobile app, web player, admin dashboard, media transcoding pipeline and a real-time
event pipeline, running in production on AWS.

[**Live web player**](https://one-melody.one-org.me) · [Architecture](#-architecture) · [Engineering deep dives](#-engineering-deep-dives) · [Tech stack](#-tech-stack) · [Run it locally](#-run-it-locally)

![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1-brightgreen?logo=springboot)
![Kafka](https://img.shields.io/badge/Kafka-Aiven-E2231A?logo=apachekafka)
![Bun](https://img.shields.io/badge/Bun-1.3-black?logo=bun)
![Next.js](https://img.shields.io/badge/Next.js-16-black?logo=next.js)
![React Native](https://img.shields.io/badge/React%20Native-Expo%2058-000020?logo=expo)
![AWS](https://img.shields.io/badge/AWS-EC2%20·%20Terraform-FF9900?logo=amazonaws)

</div>

---

## 📖 What is One Melody?

One Melody is a Spotify-style music streaming service. Listeners stream songs, watch music
videos, follow artists, build and share playlists, and get recommendations tuned to their
taste and mood. Admins upload new music, which an automated pipeline transcodes, analyses
and publishes within minutes.

I built it to learn how a real streaming product works end to end, not just a single API.
That meant answering questions like these:
- How do you turn one uploaded file into adaptive streams for every connection speed?
- How do you count millions of plays without slowing the app down or double-counting?
- How do you run all of it on a student budget without it falling over?

| | |
|---|---|
| **Built by** | One developer: design, backend, frontend, mobile, DevOps and infrastructure |
| **Codebase** | Java and TypeScript in one monorepo; 950+ commits |
| **Services** | 2 backend services (core API, media pipeline) and 3 client apps |
| **APIs** | ~95 listener endpoints and 100+ admin routes |
| **Tests** | 400+ automated tests: unit, integration, Postgres and Kafka container tests, Playwright |
| **Runs on** | 2 AWS EC2 servers (Terraform), Aiven Postgres + Kafka, Aiven Valkey (cache), Neon Object Storage + ImageKit, Vercel |

---


## ✨ Highlights

- **Adaptive streaming pipeline:** every upload becomes HLS + DASH audio at 128/240/320 kbps,
  a music video ladder (360p to 1080p), and a silent vertical canvas loop. Encoding uses the
  GPU or hardware encoder when one is available.
- **Event-driven, but simple:** side effects go through Kafka with a transactional outbox and
  Avro contracts with CI-enforced compatibility; the consumers live inside the one backend and
  are duplicate-safe.
- **Recommendations that actually personalise:**
  - Recombee supplies candidates; my own ranking engine re-ranks them using audio features
    (tempo, energy, valence, danceability) and the genres the user picked.
  - Mood radio and cold-start ranking for new users are built on the same features.
- **Cost-aware, solo-friendly engineering:** cut background Redis traffic by about 90%, then
  made Redis cache-only and folded eight services into two, so one person can run it.
- **Production-grade operations:**
  - images promoted to a `:stable` tag, with one-step rollback;
  - OpenTelemetry tracing and alerting;
  - Terraform-managed infrastructure;
  - secrets in Infisical (dev and prod environments), fetched at start-up.
- **Polished clients:**
  - gapless playback and crossfade;
  - an offline-aware home screen that streams in section by section (Server-Sent Events);
  - telemetry that survives being offline;
  - share links with rich previews.

---

## 🎧 Product tour

### For listeners: mobile app and web player

- **Listen:** adaptive streaming that adjusts to the network, plus gapless playback,
  optional crossfade, synced lyrics and a queue.
- **Pick up anywhere:** playback position syncs, so you can resume on another device.
- **Discover:**
  - search across songs, artists, playlists and even lyric lines;
  - "Made for you" picks, song radio, session radio and **mood radio**.
- **Home that loads instantly:** sections stream in as each one is ready. The last home
  screen is cached, so the app opens instantly even offline.
- **Your library:** favourites, followed artists, listening and search history, and
  personal playlists. Playlists can be private or shared by link, saved by others, or duplicated.
- **Shorts:** a vertical video feed of short clips with their own sound, posted by One
  Melody or by listeners and optionally linked to a song. There's a "For you" ranking,
  likes, sharing and reporting, plus uploads straight from the camera roll.
- **Canvas:** silent looping visuals behind the player and on playlist pages.
- **Onboarding:** pick favourite artists and genres, and recommendations work from the first play.
- **Share:** song links open a public page with artwork and Open Graph previews.

### For the team: admin dashboard

- **Upload and publish:** upload audio, video, cover art and a background loop, then watch each
  processing step live, with timings. Failed jobs can be retried, cancelled or recovered.
- **Shorts moderation:** upload official shorts, hide or delete any short, work through
  listener reports, and ban accounts from posting.
- **Catalog management:** songs, artists, playlists and featured content, with bulk-friendly
  data tables, server-side filters and CSV export.
- **Catalog health:** automatically finds songs missing media, lyrics, audio features or
  search entries, and fixes them in one click.
- **Moderation and access:**
  - block, demote or delete listener accounts;
  - view and revoke sessions;
  - role-based actions, with typed confirmation before anything destructive.
- **Operations view:** platform stats, service health and a live heartbeat from the media pipeline.

---

## 🏗 Architecture

```mermaid
flowchart LR
  subgraph Clients
    app[Mobile app<br/>Expo / React Native]
    web[Web player<br/>Next.js]
    adminui[Admin dashboard<br/>Next.js]
  end

  subgraph core_server [Core server · EC2]
    caddy1[Caddy · auto TLS]
    core[Core API<br/>Spring Boot<br/>app + admin API · Kafka consumers]
  end

  subgraph processing_server [Processing server · EC2]
    caddy2[Caddy · auto TLS]
    proc[Media pipeline<br/>Bun + FFmpeg]
  end

  pg[(Postgres · Aiven)]
  kafka[(Kafka · Aiven<br/>3 topics · Avro)]
  redis[(Redis · Upstash<br/>cache only)]
  s3[(Neon Object Storage + ImageKit CDN)]
  inngest[Inngest<br/>workflow engine]
  ext[Algolia search<br/>Recombee recs<br/>email provider]

  app & web & adminui --> caddy1 --> core
  core --> pg & redis & ext
  core -- telemetry · outbox --> kafka -- consumers --> core
  core -- job events --> inngest -- step calls --> caddy2 --> proc
  proc --> s3 & ext
  proc -- progress webhooks --> caddy1
  app & web -- HLS segments --> s3
```

**Why two servers?** Listener traffic is latency-sensitive; transcoding is CPU-heavy. The
core server runs the one API (listeners and admins) and its Kafka consumers. The processing
server only runs the media pipeline, so a big upload can never slow down someone's playback.
Postgres and Kafka are managed (Aiven), and dev uses the same cluster.

**A request, end to end:**
1. Caddy terminates TLS and proxies to the core API.
2. Spring Security validates the JWT: a bearer token for the app, an HttpOnly cookie for the web.
3. The core API answers from the Redis cache where it can, otherwise from Postgres.
4. Media never passes through the API: clients stream HLS straight from the CDN.
5. Listening activity is published to Kafka and processed asynchronously by the API's own consumers.

| Service | Stack | Role |
|---|---|---|
| **Core API** (`coreEngine/`) | Spring Boot 4.1, Java 21 virtual threads, JPA, Spring Security, Spring Kafka | The only backend: listener API, admin API (`/admin/**`), pipeline webhooks (`/webhook/**`), outbox relay, mail and activity consumers |
| **Media pipeline** (`audioProcessing/`) | Bun, Inngest, FFmpeg | Validate, transcode, analyse, index and publish uploads |
| **Event contracts** (`communication/`) | Avro | Event schemas and topic names, shared by producer and consumers |
| **Web player** (`audioFrontend/`) | Next.js 16, React 19, Tailwind 4 | Browser listening experience |
| **Admin dashboard** (`adminFrontend/`) | Next.js 16, TanStack Query/Table, React Hook Form, Zod | Operations UI |
| **Mobile app** (`audioApp/`) | Expo SDK 58, React Native, expo-audio | iOS and Android app |
| **Schema** (`migration/`) | Flyway | 23 versioned migrations; the single source of truth for the schema |

---

## 🧩 Service architectures

The diagram above shows how the services talk to each other. This section zooms into each
one: what is inside it, and why it is built that way.

Three shared pieces sit underneath all of them:
- **`communication/`**: the Avro schemas and topic names. The producers and consumers build
  against this one module, so they can't drift apart.
- **`migration/`**: the only place the schema changes. The core API runs Hibernate in
  *validate* mode and its JDBC code never creates tables, so a missing migration stops the
  core API at boot instead of corrupting data.
- **`infra/`**: Terraform for the VPC, both EC2 servers and IAM (`environments/production`), and the Neon storage project and buckets (`environments/neon`); plus the Kafka topic
  list, alert rules and the secrets guide.

### Core API · `coreEngine/`

```mermaid
flowchart TB
  client["Web player · Mobile app"] --> caddy["Caddy · TLS"]
  caddy --> sec["Spring Security<br/>bearer · cookie + X-Melody-Client · ?token for SSE"]
  sec --> rl["Rate limiters<br/>auth · telemetry · shorts"]
  rl --> ctrl["Controllers<br/>songs · home · search · recs · playlists · auth · telemetry · shorts"]
  ctrl --> svc["Services"]
  svc --> cache[("Redis<br/>cache only")]
  svc --> jpa["JPA + JDBC"] --> pg[("Postgres · Aiven<br/>data · OTPs · sessions · outbox")]
  svc --> rank["Ranking engine"] --> recombee["Recombee"]
  svc --> algolia["Algolia"]
  svc -- "favourite, follow, signup..." --> outbox["Outbox bridge<br/>same transaction"] --> pg
  outbox -. "after commit: in-process wake-up" .-> relay["Outbox relay"] --> kafka[("Kafka")]
  kafka --> consumers["Mail + activity consumers"] --> pg
  ctrl -- "plays, skips, searches" --> tel["Telemetry producer · Avro"] --> kafka
  ctrl -- "home sections" --> sse["Server-Sent Events"] --> client
```

**What it does:** everything a listener touches (sign-in, catalog, home, search,
recommendations, playlists, history, playback progress, shorts and telemetry), plus the admin
API and the Kafka consumers described below.

**Why it's built this way:**
- **Latency first.** Java 21 virtual threads let blocking JPA calls scale without a reactive
  rewrite. Hot reads come from Redis, and media never passes through the API at all: clients
  get S3/CDN keys and stream directly.
- **Writes and events can't disagree.** When a listener favourites a song, the change and its
  outbox row commit in one transaction. The relay publishes it later, so a Kafka outage never
  loses the event or fails the request.
- **Telemetry is fire-and-forget.** Plays and skips go straight to Kafka as Avro, off the
  request thread. A warm-up at startup opens the producer connection so the first play
  isn't slow.
- **One API, two kinds of client.** The app sends a bearer token. The web uses HttpOnly
  cookies, accepted only with the `X-Melody-Client` header, which a cross-site form can't
  send. That is what makes cookie auth CSRF-safe without CSRF tokens.
- **Recommendations are re-ranked, not just fetched.** Recombee returns candidates, and my
  ranking engine re-orders them with audio features and the user's chosen genres.

### Admin API · `coreEngine/…/Admin`

**What it does:** the control plane, inside the core API. Admins manage songs, artists,
playlists, shorts and users, run upload jobs, check catalog health and see listening analytics.
The media pipeline reports each upload and delete step back to `/webhook/job/*` and `/webhook/delete/*`.

**Why it's built this way:**
- **One backend.** The admin routes used to be a separate Django service. They now live in
  coreEngine with the same URLs and JSON, so the admin dashboard only changed its base URL.
- **Separate security chain.** `/admin/**` and `/webhook/**` use admin sessions (OTP login,
  Postgres-backed) or a service API key, never the listener JWT.
- **It owns the job, not the encoding.** Creating a job is fast; the heavy work goes to
  Inngest, and only the finalize webhook turns a job into a real `songs` row.

### Media pipeline · `audioProcessing/`

```mermaid
flowchart LR
  ev["audio/fetchjob"] --> fetch["fetch-job"]
  fetch --> orch["transcode-song<br/>orchestrator"]
  orch --> a["transcode-audio<br/>AAC ladder"]
  orch --> v["transcode-video<br/>H.264 ladder"]
  orch --> c["transcode-canvas<br/>silent 9:16 clip"]
  orch --> f["extract-features<br/>BPM · loudness · energy"]
  a & v --> shaka["Shaka Packager<br/>HLS + DASH"] --> s3[("S3 prod")]
  c --> ik[("ImageKit")]
  a & v & c & f --> done["POST transcoded"]
  done --> rec["index Recombee"] --> alg["index Algolia"] --> fin["finalize"]
  hw["Hardware probe<br/>VideoToolbox · NVENC · QSV · AMF · VA-API"] -.-> a & v & c
```

**What it does:** turns raw uploads into streamable media. The same engine also processes
shorts and runs the delete chain (Algolia → Recombee → ImageKit → S3).

**Why it's built this way:**
- **Inngest instead of a hand-made queue.** Each box above is a separate durable step with
  its own retries. If the server restarts mid-job, Inngest replays from the last finished
  step. This replaced a Redis queue and its polling workers.
- **Fan-out, then fan-in.** Audio, video, canvas and features don't depend on each other, so
  they run in parallel and the slowest one sets the total time.
- **Bun + FFmpeg directly.** FFmpeg and Shaka run as child processes with no wrapper library,
  so every flag is visible and testable.
- **Built to be cancelled.** Every function listens for `audio/job.cancel`, and an admin can
  cancel or fully clean up a job (local files and S3) from the dashboard.

The full flow is explained in [deep dive 1](#1-turning-one-upload-into-adaptive-streams).

### Kafka consumers · `coreEngine/…/Activity`, `…/Mail`, `…/Events/Kafka`

```mermaid
flowchart LR
  pg[("Postgres<br/>outbox_events")] --> relay["OutboxRelay"]
  wake["after-commit signal<br/>(in-process)"] --> relay
  relay --> email[("notification.email.v1")]
  relay --> act[("activity.v1")]
  tel["Telemetry producer"] --> act
  email --> mail["EmailConsumer"] --> prov["SMTP · SES · Resend"]
  act --> ac["ActivityConsumer<br/>5 s batches"] --> h[("user_history · stream counts<br/>song_timeline · song_listen_daily · song_quality_daily")]
  ac --> ext["Recombee · Algolia"]
  relay & mail & ac -. "after retries" .-> dlq[("pipeline.dlq.v1")]
```

**What it does:** every side effect of listening and engagement (history, stream counts,
per-second skip analytics, search and recommendation sync) and all email.

**Why it's built this way:**
- **Inside the API, not beside it.** These used to be a separate Kafka Streams service and a
  Bun mail worker. For one developer, three Kafka topics and in-process consumers do the same
  job with one thing to deploy. `KAFKA_CONSUMERS_ENABLED` / `OUTBOX_RELAY_ENABLED` switch them off.
- **The relay is woken, not polling.** It runs right after a commit (an in-process event), at
  start-up, and in a 6-hour safety sweep, so Postgres isn't polled.
- **Replays are always safe.** Every event has an id. A play is counted only when its history
  row is new, and the analytics upserts are additive per batch.
- **Batching where the far side is slow.** Recombee and Algolia get one batch per poll instead
  of one HTTP call per event.
- **Nothing is silently dropped.** Email retries three times with backoff, then lands in the
  dead-letter topic (without the body), which the admin dashboard counts.

### Web player · `audioFrontend/`

```mermaid
flowchart TB
  pages["Next.js App Router pages"] --> rq["TanStack Query<br/>server data"]
  pages --> store["Redux Toolkit<br/>player · queue slices"]
  rq & store --> api["API client<br/>cookies + X-Melody-Client<br/>refresh on 401"]
  api --> core["Core API"]
  store --> hls["hls.js player"] --> cdn[("S3 · CDN segments")]
  store --> canvas["Canvas loop<br/>ImageKit"]
  store --> tel["Listen tracker"] --> api
```

**What it does:** the full listening experience in the browser, plus public share pages with
Open Graph previews.

**Why it's built this way:**
- **Tokens never reach JavaScript.** Auth lives in HttpOnly cookies; the client only adds the
  `X-Melody-Client` header and retries once after a silent refresh.
- **Two kinds of state, two tools.** Server data (songs, playlists, home) is cached by TanStack
  Query. The player and queue are local, fast-changing state in Redux slices, where queue logic
  stays in plain reducers and actions.
- **Media straight from the CDN.** `hls.js` picks the rendition that fits the connection; the
  API only hands out keys.

### Admin dashboard · `adminFrontend/`

```mermaid
flowchart TB
  pages["Pages<br/>songs · artists · playlists · users · shorts · jobs · catalog health"] --> table["TanStack Table<br/>server-side filters · CSV"]
  pages --> forms["React Hook Form + Zod"]
  table & forms --> rq["TanStack Query"] --> api["adminFetch<br/>session cookie"] --> admin["Core API · /admin"]
  forms -- "presigned PUT" --> s3[("S3 temp bucket")]
  pages -- "jobs page, visible tab only" --> poll["live job progress"] --> api
```

**What it does:** the operations UI for uploads, moderation and catalog health.

**Why it's built this way:** most screens are big, filterable tables, so TanStack Table with
server-side filtering keeps them fast at catalog scale. Forms are validated by Zod schemas
before they hit the API, and destructive actions need typed confirmation. Uploads go
directly to S3 with presigned URLs, so large files never pass through the API. Job progress
polls only while the tab is visible, which matters on pay-per-request infrastructure.

### Mobile app · `audioApp/`

```mermaid
flowchart TB
  screens["Expo Router screens"] --> store["Redux Toolkit<br/>auth · player · queue"]
  screens --> rq["TanStack Query<br/>persisted home cache"]
  store --> player["Player service<br/>transition · crossfade · seek guard · sleep timer"]
  player --> pool["Audio player pool<br/>expo-audio · next track preloaded"] --> cdn[("S3 · CDN HLS")]
  player --> lock["Lock-screen controls"]
  player --> tracker["Listen tracker"] --> tq["Telemetry queue<br/>on device · UUID v7"]
  tq -- "batches of 50, retry when online" --> api["API client<br/>bearer token"] --> core["Core API"]
  rq --> api
```

**What it does:** the iOS and Android app, with shorts, canvas, lyrics and offline-aware home.

**Why it's built this way:**
- **Gapless by design.** A small pool of players preloads the next track, and a transition
  controller hands over at the right moment. The crossfade and handover maths are pure
  functions, so they are unit-tested.
- **Telemetry survives bad networks.** Every play and skip is stored on the device first and
  sent in batches. The server drops duplicate ids, so retries can't double-count.
- **Opens instantly.** The last home screen is persisted, so the app shows content before the
  network answers, then the live sections stream in.

---

## 🔬 Engineering deep dives

These are the problems that took the most thought. Each one shows the problem, the
approach, and why it was built that way.

### 1. Turning one upload into adaptive streams

**Problem:** an admin uploads one large audio or video file. Listeners on 3G and on fibre
both need smooth playback, and a corrupt upload must never reach the catalog.

**Approach:** an [Inngest](https://www.inngest.com/) workflow where each stage is a durable,
retryable step. The media pipeline (`audioProcessing/`, Bun + FFmpeg) only does the heavy
work; the core API owns the job record and decides when a song goes live.

```mermaid
sequenceDiagram
  autonumber
  participant UI as Admin dashboard
  participant A as Core API (/admin, /webhook)
  participant T as S3 temp bucket
  participant I as Inngest
  participant P as Media pipeline (Bun)
  participant S as S3 prod bucket
  participant K as ImageKit

  UI->>A: create job (title, artist, clip range)
  A-->>UI: presigned upload URLs
  UI->>T: PUT audio, video, cover
  A->>I: event audio/fetchjob
  I->>P: fetch-job
  P->>A: GET /webhook/job/id (keys, clip range)
  P->>P: transcode-song fans out 4 steps in parallel
  P->>T: download sources
  P->>S: audios/id/ HLS + DASH
  P->>S: videos/id/ HLS + DASH
  P->>K: canvas clip id_canvas.mp4
  P->>A: POST transcoded (keys, duration, audio features)
  P->>A: index in Recombee, then Algolia
  P->>A: POST finalize
  A->>A: create Song row, delete temp files, job COMPLETED
```

**The four parallel steps:**

| Step | What it produces | How | Stored as |
|---|---|---|---|
| **Audio** | Adaptive audio stream | 3 AAC renditions (128 / 240 / 320 kbps, 44.1 kHz stereo), packaged by **Shaka Packager** into HLS (`master.m3u8`) and DASH (`master.mpd`) with 4-second segments | `audios/<songId>/` in the prod bucket → `songs.song_key` |
| **Music video** | Adaptive video stream | H.264 ladder 1080p / 720p / 480p / 360p (capped at 720p by default, never above the source height) with one shared AAC track, also packaged by Shaka | `videos/<songId>/` in the prod bucket → `songs.full_video_key` |
| **Canvas** | The silent looping visual behind the player | Cuts the admin-chosen range (15 s by default), strips the audio, crops to portrait 720×1280 at 800 kbps, `+faststart` so it plays instantly | ImageKit `/songs/videos/<songId>_canvas.mp4` → `songs.video_key` |
| **Audio features** | Tempo, energy, valence, danceability (plus loudness and others) | Decodes the first 60 s to mono PCM, detects BPM with `music-tempo`, measures loudness with FFmpeg's EBU R128 filter, then derives the scores from RMS, peaks, zero-crossings and beat regularity. Heuristic, not a trained model, and non-fatal if it fails | Columns on `songs`, and item properties in Recombee |

If an admin uploads only a video, the audio step extracts the soundtrack from it first, so
every song still gets an audio stream.

**Why it is built this way:**
- **Fail fast:** every file is checked with `ffprobe` (exists, non-empty, has the expected
  streams and a duration) before any expensive work starts. A bad file fails the job with a
  non-retriable error instead of retrying forever.
- **Hardware encoding:** the pipeline probes for VideoToolbox, NVENC, Quick Sync, AMF or VA-API
  and falls back to `libx264`. A concurrency limiter (2 jobs by default) stops one big upload
  from starving the server.
- **Two buckets:** raw uploads land in a temporary bucket and only finished, packaged output
  reaches the production bucket that the CDN serves. Temp files are deleted at finalize.
- **The canvas is on ImageKit, the streams are on S3:** the canvas is one small MP4 that loops,
  so an image CDN with on-the-fly transforms suits it. HLS segments are many small files
  read in sequence, which S3 behind a CDN serves cheaply.
- **Durable progress:** each step reports to the core API through webhooks
  (`transcoding-started`, `transcoded`, `audio-features`, `finalize`, `failed`), authenticated
  with a shared API key. The dashboard shows live progress, and a crash resumes from the last
  completed step instead of starting over.
- **Search and recs before publish:** a song is indexed in Recombee and Algolia *before* it is
  marked live, so it never appears in the app without being findable.
- **Cancellable and tidy:** every step listens for a cancel event, temporary files are tracked
  and cleaned up even on failure, and deletes run as their own step chain across Algolia,
  Recombee, ImageKit and S3. Re-processing just the audio or just the video reuses the same
  steps and replaces the old files.

### 2. Counting plays correctly with an event pipeline

**Problem:** every play, skip, search and favourite has to update stats, history,
recommendations and search ranking. Doing all of that inside the request made the API
slow. It also lost work whenever the server restarted, because the in-memory async
listeners died with it.

**Approach:** move side effects onto Kafka, designed so nothing is lost or counted twice.

- **Transactional outbox:** a state change (say, a favourite) and its event are written to
  Postgres in the *same transaction*. A relay publishes them to Kafka. If one happens, so
  does the other.
- **Idempotency everywhere:**
  - every event carries a UUID v7 id;
  - history rows are keyed on the event id (`ON CONFLICT DO NOTHING`), and a play only counts
    towards streams and analytics when its history row is actually new;
  - the outbox relay marks rows only after Kafka acknowledges them.

  Result: retries and replays are always safe.
- **Contracts as code:** the Avro schemas live in one shared module. A CI test enforces the
  same BACKWARD-compatibility rule as Schema Registry, so a breaking change fails before merge.
- **Two consumers in the API**, one per topic:
  - mail: email with backoff retries and a dead-letter topic, plus optional new-release emails
    to an artist's followers;
  - activity: listening history, per-song stream totals, a per-second "where do people skip"
    timeline, daily listens and quality, and batched Recombee / Algolia updates.
- **Resilient by design:**
  - If Kafka goes down, the app keeps telemetry and retries.
  - Favourites still save, and their events publish seconds after Kafka returns (9 s in testing).
- **Migrated, then simplified twice:** the pipeline first ran next to the old in-process
  listeners behind a feature flag. Once proven, the flag and old listeners were deleted. Later
  the 17 Redpanda topics, the Kafka Streams service and the mail worker were folded into three
  Aiven topics consumed by the API itself, which kept the guarantees with far fewer moving parts.

### 3. Engineering for cost: a 90% cut in Redis traffic

**Problem:** Upstash Redis used about 500k commands in two weeks, close to the free-tier
limit. Almost none of it was real traffic.

**What I found:** pay-per-command Redis bills even a blocking read that waits and finds
nothing. Background loops were burning ~50k commands a day:
- a mail worker and a cancel worker each polled every 4 s, around the clock;
- a heartbeat ran every 10 s;
- the admin jobs page refreshed every 4 s.

**Fixes:**
- **Mail worker:** one long blocking wait (55 s) instead of polling, shortened only when a
  delayed retry is due.
- **Dead code:** deleted the cancel worker (Inngest already handled cancellation).
- **Heartbeat:** once a minute instead of every 10 s.
- **Admin dashboard:** polling only while the tab is visible, and session renewal at most
  every 10 minutes.
- **Listening progress:** saved every 60 s instead of 20 s.

**Result:** about **50k → 4k commands a day**. Later Redis became cache-only: OTPs, the
token blacklist and playback progress moved to Postgres, rate limits moved into memory, and
the mail worker disappeared, so no background loop touches Redis at all.

The same thinking applies to Postgres:
- health checks never touch the database;
- the outbox relay is woken in-process after a commit instead of polling;
- expired auth rows are cleaned up once an hour.

### 4. Authentication that's secure and pleasant

- **Passwordless sign-in:** email one-time codes. The flow returns a short-lived temp token.
  - Codes expire in 10 minutes and allow 5 attempts.
  - Resends have a 60 s cooldown.
  - Every auth endpoint is rate-limited per IP.
- **Two client types, one API:** the mobile app uses bearer tokens; the web apps use
  **HttpOnly cookies**, so no token is ever readable by page scripts.
- **Sessions you can see:** each device is a session you can list and revoke. Refresh
  tokens rotate, and logout blacklists the token in Postgres.
- **Nothing secret is stored in plain text:** codes, admin tokens and rotated refresh tokens
  are kept as SHA-256 hashes and compared in constant time.
- **One login system per audience:** admins sign in with their own email codes and
  Postgres-backed sessions on a separate security chain, so revoking an admin session is
  instant everywhere and listener tokens can never reach `/admin`.

### 5. A player that feels native

- **Gapless playback and crossfade:** the next track is preloaded and handed over
  precisely. The handover math is pure functions, so it's unit-tested.
- **Offline-first telemetry:** every interaction gets a UUID v7 and is stored on the
  device, then sent in batches of up to 50.
  - Retries are safe because the server drops duplicates.
  - If an older server has no batch endpoint, the app falls back to single calls automatically.
- **Instant home:** the home API streams sections over Server-Sent Events as each one is
  ready. The client persists the last result, so the app opens with content even offline.

### 6. Shipping safely

- **CI tests only what changed:** a path filter detects which services a change touches
  and runs only their test suites.
- **Promoted releases:** images are built per commit, and production runs only a
  **promoted `:stable`** tag. Watchtower deploys it within 30 seconds, and
  `:stable-previous` allows a one-step rollback.
- **Infrastructure as code:** Terraform defines the VPC, EC2, S3, private network rules
  and per-server IAM roles. Secrets live in Infisical.
- **Observability:** OpenTelemetry traces, metrics and logs from every service, with
  alerts on 5xx rate, p95 latency, failed jobs, the pipeline heartbeat and mail failures.

---

## 🧰 Tech stack

| Layer | Technologies |
|---|---|
| **Backend** | Java 21, Spring Boot 4.1 (Web, Security, Data JPA, JDBC, Kafka), Bun, TypeScript, Express |
| **Streaming and events** | Apache Kafka (Aiven), Spring Kafka, Avro, Schema Registry, transactional outbox |
| **Media** | FFmpeg, HLS, hardware encoding (VideoToolbox, NVENC, QSV, VA-API), Inngest workflows |
| **Data** | PostgreSQL (Aiven), Flyway, Redis (Upstash, cache), Algolia, Recombee |
| **Frontend** | Next.js 16, React 19, Tailwind CSS 4, TanStack Query and Table, React Hook Form, Zod |
| **Mobile** | React Native, Expo SDK 58, expo-audio, AsyncStorage |
| **Infrastructure** | AWS (EC2, S3, VPC, IAM), Infisical, Aiven, Terraform, Docker Compose, Caddy, Watchtower, Vercel |
| **Quality and ops** | JUnit 5, Testcontainers (Postgres, Redpanda), Bun test, Jest, Playwright, GitHub Actions, OpenTelemetry |

---

## 🧪 Quality

| Area | Tests |
|---|---|
| Core API | ~275 tests: controllers, services, security, caching, the admin API against real Postgres (songs, jobs, pipeline webhooks, delete chain, analytics, accounts), Kafka producer / relay / consumers against a real broker |
| Event contracts | Schema compatibility against committed snapshots, outbox conversion, UUID v7 ids |
| Media pipeline | Transcoding, validation, hardware-encoder detection, audio features, the concurrency limiter |
| Mobile app | 118 tests: queue logic, player math, the offline telemetry queue |
| Admin dashboard | Playwright end-to-end smoke tests |

Before the event pipeline shipped, I also ran it end to end against real Postgres, Redis
and Kafka:
- sign-up with an emailed code;
- batched plays, with a deliberate duplicate dropped;
- stats, history and sessions written correctly;
- a Kafka outage and its recovery.

---

## 🚀 Run it locally

**You'll need:** Java 21, Bun 1.3+, Node 20+, Docker, FFmpeg, plus cloud services that dev uses directly: Postgres (Aiven), Kafka (Aiven) and
Redis (Upstash, cache only).

```bash
# 1. Secrets: no .env files. Install the Infisical CLI and log in (see infra/SECRETS.md)
infisical login

# 2. Create the database schema
./migration/dev_run.sh

# 3. Start local infrastructure
docker compose up -d                            # Inngest dev server, http://localhost:8288
# Postgres, Kafka and Redis are the cloud ones (their secrets are in Infisical); nothing else runs in Docker.

# 4. Start the services (one terminal each). Every service has dev_run.sh (dev secrets)
#    and production_run.sh (prod secrets, asks you to type "prod" first).
./mvnw -q -am -pl coreEngine install -DskipTests            # once: builds the shared contracts module
./coreEngine/dev_run.sh                                     # core + admin API :9090
cd audioProcessing && bun install && ./dev_run.sh           # media pipeline  :5010
cd audioFrontend && bun install && ./dev_run.sh             # web player      :3000
cd adminFrontend && bun install && ./dev_run.sh             # admin dashboard :3001
cd audioApp && npm install && ./dev_run.sh                  # mobile app
```

```bash
# Tests
./mvnw -pl coreEngine -am test                   # core API (Docker tests skip without Docker)
cd audioApp && npm test
cd adminFrontend && bun run test:e2e
```

> The Java modules build from the repo root, because they share the Avro contracts in
> `communication/`.

---

## 📂 Repository layout

```
coreEngine/          Core API (Spring Boot)
communication/       Shared Avro event contracts
audioProcessing/     Media pipeline (Bun + FFmpeg + Inngest)
audioFrontend/       Web player (Next.js)
adminFrontend/       Admin dashboard (Next.js)
audioApp/            Mobile app (Expo / React Native)
migration/           Flyway migrations
Docker/              Production compose files, deploy scripts, release guide
infra/               Terraform, Kafka topics and runbook, alerts, secrets guide
docs/architecture/    Generator for the interactive architecture map
assets/              Older hand-drawn architecture diagram (before the simplification)
```

### Deeper documentation

| Topic | Document |
|---|---|
| Event pipeline: topics, outbox, consumers, fresh setup | [`infra/kafka/README.md`](infra/kafka/README.md) |
| Secrets (Infisical) setup and key rotation | [`infra/SECRETS.md`](infra/SECRETS.md) |
| Terraform environments and modules | [`infra/README.md`](infra/README.md) |
| Alerts and the signals behind them | [`infra/observability/README.md`](infra/observability/README.md) |
| Image tags, promotion and rollback | [`Docker/RELEASES.md`](Docker/RELEASES.md) |
| Interactive architecture map (every function, endpoint, table and topic) | [`docs/architecture/README.md`](docs/architecture/README.md) |

---

## 📚 What I learned

- **Distributed systems are about failure, not the happy path.** Most of the event
  pipeline's code exists for duplicates, outages, retries and replays. The hard question
  is always "what happens if this crashes halfway?"
- **Cost is an engineering constraint.** On pay-per-request and serverless infrastructure,
  a harmless-looking polling loop can use up a month's quota in two weeks. Every background
  loop now gets a "what does this cost per day?" check.
- **Make change safe before making it big.** Feature flags, a dual-run mode, promoted
  releases and backward-compatible schemas let large changes ship without big-bang risk.
- **Tests that use real infrastructure catch real bugs.** Container tests against Kafka and
  Postgres, plus a full end-to-end run, found problems unit tests never would. Examples: a
  producer blocking a request thread on a cold start, and events waiting too long after an outage.
- **Product thinking matters as much as code.** An instant home screen, gapless playback
  and share previews are small to build but decide how the product *feels*.

## 🗺 Roadmap

- [x] Cut over to the Kafka pipeline fully and delete the legacy paths
- [ ] SASL authentication on Kafka, and a managed multi-broker cluster
- [ ] A staging environment, with migrations run automatically in the deploy pipeline
- [ ] Analytics pages in the admin dashboard, built on the new stats tables
- [ ] Usage alerts for the database and Redis quotas
- [ ] Offline downloads in the mobile app

---

<div align="center">

**Built by Karan Kumar**, B.Tech Electronics & Communication Engineering, NIT Silchar

[GitHub](https://github.com/karankumar786786) · [LinkedIn](https://www.linkedin.com/in/karan-saw-75a3b8391/) · LeetCode 500+ problems

*If this project interests you, I'd love to talk about it.*

</div>
