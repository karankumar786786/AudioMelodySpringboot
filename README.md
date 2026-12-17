<div align="center">

# One Melody — Distributed Media & Audio Streaming Platform

**Production-grade adaptive audio, music video, and short-form media streaming platform**
built on a Java 21 / Spring Boot 4.1 core API, an Inngest + FFmpeg / Shaka Packager media
transcoding pipeline, an Avro-backed Kafka + Neon Object Storage data lake pipeline,
TTL-managed Aiven Valkey state, cross-platform web, mobile, and admin clients, and
custom-domain transactional email delivery—provisioned via Terraform across Render, Vercel,
Aiven, Neon Object Storage, ImageKit, Infisical, and Resend.

[**Live Web Player**](https://one-melody.one-org.me) · [System Overview](#-system-overview) · [Architecture](#-architecture) · [Service Architectures](#-service-architectures) · [Infrastructure & Deployment](#-infrastructure-secrets--deployment) · [Engineering Deep Dives](#-engineering-deep-dives) · [Local Setup](#-local-setup)

![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1-brightgreen?logo=springboot)
![Kafka](https://img.shields.io/badge/Kafka-Aiven-E2231A?logo=apachekafka)
![Bun](https://img.shields.io/badge/Bun-1.3-black?logo=bun)
![Next.js](https://img.shields.io/badge/Next.js-16-black?logo=next.js)
![React Native](https://img.shields.io/badge/React%20Native-Expo%2058-000020?logo=expo)
![Render](https://img.shields.io/badge/Render-Docker%20·%20Terraform-46E3B7?logo=render)
![Resend](https://img.shields.io/badge/Resend-Custom%20Domain-000000?logo=resend)

</div>

---

## 📖 System Overview

One Melody is a full-stack digital media streaming platform engineered for low-latency
playback, CPU-intensive media transcoding, decoupled data-lake analytics, and personalized
discovery across web, mobile, and administrative control planes.

The architecture solves three core distributed-systems challenges:
- **Adaptive Media Delivery:** Converting raw audio and video uploads into multi-bitrate HLS and DASH streams, looping vertical canvases, and extracted acoustic features with durable, step-level retries.
- **Lake-Backed, Watermarked Analytics:** Archiving high-volume telemetry from Kafka into private object storage and rolling up stream totals, skip heatmaps, and user taste profiles into PostgreSQL once an hour—keeping per-play writes off the transactional database.
- **Right Store for Every Kind of State:** Separating durable catalog/analytics records (Aiven PostgreSQL), raw event history (Neon Object Storage private lake), device-local playback history (`localStorage` / `AsyncStorage`), and TTL-expiring auth/session/progress state + read-through cache (Aiven Valkey).

| Dimension | Specification |
|---|---|
| **Architecture** | 2 decoupled backend services (`coreEngine`, `audioProcessing`) + 3 client applications (`audioFrontend`, `adminFrontend`, `audioApp`) |
| **Codebase Scope** | Java 21 & TypeScript monorepo; 1,100+ commits; 27 versioned Flyway migrations (`V1`–`V27`) |
| **API Surface** | 28 controllers, 201 handler methods (216 HTTP route mappings): 99 listener/auth/shorts, 87 admin, 15 webhooks + 5 Actuator endpoints |
| **Event & Lake Pipeline** | 16 Avro schemas compiled into `communication/`, CI-enforced `BACKWARD` compatibility, 3 Aiven Kafka topics, and `one-melody-lake` hourly rollups |
| **Verification** | JUnit 5, Spring Boot integration & Testcontainers (PostgreSQL, Redpanda, Valkey), Bun test, Jest, Playwright E2E |
| **Production Stack** | Render (`one-melody-core`, `one-melody-processing`), Vercel (`audioFrontend`, `adminFrontend`), Aiven (PostgreSQL, Kafka, Valkey), Neon Object Storage (3 buckets), ImageKit CDN, Inngest Cloud, Infisical, Resend |

---

## ✨ Key Engineering Highlights

- **Adaptive Transcoding & Packaging Pipeline:** Transforms uploaded media into 3 AAC audio tiers (`128 / 240 / 320 kbps` HLS + DASH), an H.264 video ladder (`360p–1080p`), and portrait canvas loops (`720×1280`), with automatic hardware encoder probing (`VideoToolbox`, `NVENC`, `QSV`, `AMF`, `VA-API`) and Inngest durable execution.
- **Data Lake + Hourly Watermarked Rollups:** `LakeArchiver` streams `activity.v1` events as gzipped JSON Lines into a private Neon Object Storage bucket (`one-melody-lake`), committing Kafka offsets only after upload succeeds; an hourly Inngest cron triggers `HourlyAggregator` to update `song_metadata.total_streams`, analytics tables, and `user_taste` in one advisory-locked PostgreSQL transaction.
- **Transactional Outbox & Avro Contracts:** Writes domain mutations and `outbox_events` atomically in PostgreSQL, relays batches via `FOR UPDATE SKIP LOCKED` on post-commit wake-up signals, and validates `BACKWARD` Avro schema compatibility in CI prior to merge.
- **Hybrid Recommendation & Taste Engine:** Combines Recombee collaborative-filtering candidates with `user_taste` profiles (time-decayed genre weights, recent seeds) and a deterministic Java re-ranking scorer weighted by acoustic features (BPM, energy, valence, danceability, loudness) and artist/album diversity caps.
- **Right Store for Each Kind of State (~90% Redis Command Reduction):** Eliminated continuous polling loops (~50k → ~4k commands/day), kept PostgreSQL strictly for durable records, stored short-lived ephemeral state (OTPs, listener & admin sessions, refresh token rotation grace windows, JWT blacklist, playback progress) in **Aiven Valkey** under `state:` TTL keys with zero cleanup jobs, and pushed recently played history onto client devices.
- **Segregated Multi-Client Security:** Isolates `/admin/**` and `/webhook/**` on an `@Order(1)` Spring Security chain with Valkey-backed admin sessions and constant-time service API keys, while listener clients use Bearer JWTs (mobile) or `HttpOnly` cookies paired with CORS-preflighted `X-Melody-Client` headers (web).
- **Custom-Domain Email Delivery via Resend:** Processes OTP and release notification events asynchronously from `notification.email.v1` via Resend's HTTP API on a verified domain, guarded by Caffeine idempotency caching, exponential backoff, and smart dropping of expired OTPs (`mail.dropped`).

---

## 🎧 Platform Capabilities

### Listener Clients (Web Player & Mobile App)
- **Adaptive Playback:** Bitrate-adaptive HLS/DASH audio and video streaming, gapless track preloading, configurable crossfade, synced lyrics, and multi-device playback position resume (Valkey `30 d` TTL).
- **Discovery & Personalization:** Instant search across tracks, artists, playlists, and lyrics (Algolia); onboarding genre/artist selection; personalized feeds, song radio, session radio, and mood radio powered by Recombee and `user_taste`.
- **Progressive Home Feed:** Streams home-screen sections over SSE as each resolves while hydrating immediately from cached storage when offline.
- **Library, Device History & Sharing:** Favourites, followed artists, server-persisted search history, device-local recently played history (last 50 tracks in `localStorage` / `AsyncStorage`), private or token-shared playlists, and public song share pages with Open Graph metadata and universal/app link manifests.
- **Short-Form Video Feed (Shorts):** Vertical short-form clips linked optionally to catalog tracks, with cursor-based pagination, personalized ranking, likes, reporting, and direct-to-bucket presigned uploads.

### Operations Control Plane (Admin Dashboard)
- **Upload & Pipeline Monitoring:** Direct presigned uploads for audio, video, cover art, and canvas clips; real-time stage progression, duration waterfalls, cancellation, retry, and orphaned-artifact cleanup.
- **Catalog & Health Management:** Full CRUD for songs, artists, playlists, and featured placements using server-filtered TanStack Tables with CSV export, plus automated catalog health diagnostics and one-click re-sync/re-processing.
- **Moderation & Access Control:** User account blocking, demotion, deletion, per-session inspection/revocation in Valkey, shorts moderation queues, and typed confirmation gates on destructive actions.
- **System Telemetry:** Platform statistics, queue backpressure metrics, and live media-pipeline health tracking.

---

## 🏗 Architecture

![One Melody System Architecture](assets/diagrams/01-system-architecture.svg)

<details>
<summary>Mermaid source — System Architecture</summary>

```mermaid
flowchart LR
  subgraph Clients["Client Applications"]
    app["Mobile App\nExpo 58 · Device History"]
    web["Web Player\nNext.js 16 · Device History"]
    adminui["Admin Dashboard\nNext.js 16"]
  end

  subgraph CoreSvc["Core Service · Render (coreEngine)"]
    edge1["Render Edge · TLS"]
    sec["Dual Security Chains\nJWT/Cookie | Admin/API Key"]
    api["Listener, Auth & Shorts\n/api/** · /auth/** · SSE"]
    adm["Admin & Webhooks\n/admin/** · /webhook/**"]
    svc["Catalog, Ranking & Search\nuser_taste · Recombee · Algolia"]
    state["StateKv & Cache\nOTPs · Sessions · Progress"]
    outbox["OutboxRelay & Telemetry\nSKIP LOCKED · Avro"]
    mail["EmailConsumer\nCaffeine Dedupe"]
    lake["LakeArchiver & HourlyAggregator\nArchive + Hourly Rollup"]
  end

  subgraph ProcSvc["Processing Service · Render (audioProcessing)"]
    edge2["Render Edge · TLS"]
    proc["Media Pipeline & Cron\nBun + FFmpeg + Shaka"]
  end

  pg[("Aiven PostgreSQL\nCatalog · Outbox · Stats · user_taste")]
  valkey[("Aiven Valkey\nv4: Cache + state: TTL")]
  kafka[("Aiven Kafka\n3 Topics · Avro")]
  s3[("Neon Object Storage\nProd · Temp · Private Lake")]
  ik[("ImageKit CDN\nArt + Canvas")]
  inngest["Inngest Cloud\nWorkflows + Hourly Cron"]
  resend["Resend\nCustom Domain Email"]
  ext["Algolia & Recombee"]

  app --> edge1
  web --> edge1
  adminui --> edge1
  edge1 --> sec
  sec --> api
  sec --> adm
  api --> svc
  adm --> svc
  api --> state
  adm --> state
  state --> valkey
  svc --> valkey
  svc --> pg
  svc --> ext
  svc -->|"outbox / telemetry"| outbox
  adm -->|"job events"| inngest
  api -->|"shorts events"| inngest
  outbox -->|"publish"| kafka
  kafka -->|"notification.email.v1"| mail
  kafka -->|"activity.v1"| lake
  mail --> resend
  lake -->|"jsonl.gz"| s3
  lake -->|"hourly totals"| pg
  lake -->|"batch sync"| ext
  inngest -->|"step calls"| edge2
  inngest -->|"cron :05 /webhook/lake/aggregate"| edge1
  edge2 --> proc
  proc --> s3
  proc --> ik
  proc --> ext
  proc -->|"progress webhooks"| edge1
  app -->|"HLS / DASH streams"| s3
  web -->|"HLS / DASH streams"| s3
  app -->|"artwork & canvas"| ik
  web -->|"artwork & canvas"| ik
```

</details>

**Service Boundary Rationale:** Listener requests are latency-sensitive, whereas media transcoding is CPU- and I/O-intensive. Isolating `coreEngine` (listener API, admin control plane, Kafka outbox/archiver, and hourly aggregator) from `audioProcessing` (FFmpeg/Shaka Packager workers and Inngest cron triggers) ensures heavy encoding workloads never impact API or playback latency.

**End-to-End Request Lifecycle:**
1. Render's edge terminates TLS and forwards API traffic to `coreEngine` (`one-melody-core`).
2. Spring Security validates either an admin Valkey session / service API key (`/admin/**`, `/webhook/**`) or a listener Bearer JWT / `HttpOnly` cookie (`/api/**`), verifying revocation against Aiven Valkey (`state:revoked:*`).
3. Hot catalog reads check Aiven Valkey (`v4:` read-through cache) first and fall back transparently to Aiven PostgreSQL (`HikariCP` + Hibernate/JDBC), while OTPs, sessions, and playback resume state read/write directly under Valkey `state:` TTL keys.
4. Clients never stream media bytes through the API; `coreEngine` returns storage keys so web and mobile players fetch HLS/DASH segments directly from Neon Object Storage (`one-melody-production`) and canvases/artwork from ImageKit CDN.
5. State mutations commit alongside `outbox_events` in PostgreSQL, while playback telemetry publishes to Aiven Kafka (`activity.v1`), archives to `one-melody-lake`, and rolls up into PostgreSQL + Recombee/Algolia every hour.

| Module | Stack | Role |
|---|---|---|
| **Core API** (`coreEngine/`) | Spring Boot 4.1.2, Java 21 virtual threads, JPA/JDBC, Spring Security, Spring Kafka | Unified backend: listener API, admin control plane (`/admin/**`), pipeline/lake webhooks (`/webhook/**`), outbox relay, mail consumer, lake archiver & hourly aggregator |
| **Media Pipeline** (`audioProcessing/`) | Bun 1.3, Express 5, Inngest 4, FFmpeg 7.1, Shaka Packager 3.9.3 | Validates, transcodes, extracts audio features, indexes, cleans up media assets, and hosts the hourly `lake-hourly` cron |
| **Event Contracts** (`communication/`) | Apache Avro | Shared Avro schemas (16 `.avsc` files), topic registry, and backward-compatibility snapshots |
| **Schema Migrations** (`migration/`) | Flyway + Spring Boot | Single source of truth for PostgreSQL schema evolution (`V1`–`V27`) |
| **Web Player** (`audioFrontend/`) | Next.js 16, React 19, Tailwind CSS 4, TanStack Query, Redux Toolkit, `hls.js`, `shaka-player` | Browser streaming application, device-local recently played, and public share pages |
| **Admin Dashboard** (`adminFrontend/`) | Next.js 16, React 19, TanStack Query/Table, React Hook Form, Zod | Operations, ingestion monitoring, catalog health, and moderation console |
| **Mobile App** (`audioApp/`) | React Native 0.88, Expo SDK 58, Expo Router, `expo-audio`, `expo-video`, `AsyncStorage` | Native iOS and Android streaming client |
| **Infrastructure** (`infra/`) | Terraform (`render`, `vercel`, `neon`, `infisical`), Infisical CLI | Declarative provisioning, secret wiring, Kafka topic spec, and observability rules |

---

## 🧩 Service Architectures

Three foundational modules govern shared contracts and infrastructure across every service:
- **`communication/`:** Centralizes Avro schemas and logical-to-physical Kafka topic mappings ([`Topics.java`](communication/src/main/java/me/oneorg/melody/events/Topics.java)), preventing producer/consumer schema drift.
- **`migration/`:** Owns all PostgreSQL DDL through 27 Flyway migrations (`V1`–`V27`). `coreEngine` runs Hibernate with `ddl-auto: validate` so schema mismatches fail fast at startup.
- **`infra/`:** Provisions Render services, Vercel projects/env vars (`environments/hosting/`), and 3 Neon Object Storage buckets/credentials (`environments/neon/`) via Terraform.

### Core API · `coreEngine/`

![Core API Architecture](assets/diagrams/02-core-api.svg)

<details>
<summary>Mermaid source — Core API</summary>

```mermaid
flowchart TB
  client["Web Player · Mobile App · Admin UI"] --> edge["Render Edge · TLS"]

  subgraph CoreEngine["coreEngine · Spring Boot 4.1 (Java 21 Virtual Threads)"]
    subgraph SecurityLayer["Security & Ephemeral State"]
      sec_adm["AdminSecurityConfig\nOrder 1 · Valkey Sessions & API Keys"]
      sec_app["SecurityConfig\nJWT Bearer · HttpOnly Cookie"]
      rl["In-Memory Rate Limiters\nAuth · Telemetry · Shorts"]
      statekv["StateKv & Auth Stores\nOtpStore · UserSessionStore\nRotatedTokenStore · Blacklist"]
    end

    subgraph Controllers["HTTP & SSE Controllers (28 Classes)"]
      c_auth["Auth & Sessions\n/auth/** · /api/user/sessions"]
      c_cat["Catalog, Home & Search\nSongs · Artists · Playlists · SSE"]
      c_int["Interactions, Progress & Shorts\n/api/interaction · /progress · /shorts"]
      c_adm["Admin Control Plane\n/admin/** (87 Handlers)"]
      c_wh["Pipeline & Lake Webhooks\n/webhook/** (15 Handlers)"]
    end

    subgraph Services["Domain & Integration Modules"]
      s_cat["Catalog, Search History & Playlists"]
      s_rank["Ranking Engine\nuser_taste + Audio Features + Recombee"]
      s_search["Algolia Search Client"]
      s_store["Storage & Media Clients\nS3Clients · ImageKit · Inngest"]
      s_health["SystemHealthService\nIn-Memory Heartbeat (150s)"]
    end

    subgraph EventModules["Kafka, Outbox & Lake Modules"]
      outbox["OutboxBridge & OutboxRelay\nSKIP LOCKED · Wakeup Signal"]
      tel["TelemetryProducer\nAvro Fire-and-Forget"]
      mail["EmailConsumer\nResend · SMTP · SES"]
      lake["LakeArchiver & HourlyAggregator\nS3LakeStore · ActivityTotals · UserTaste"]
    end
  end

  comm["communication/\n16 Avro Schemas"] -.-> EventModules
  mig["migration/\nFlyway V1-V27"] -.-> pg[("Aiven PostgreSQL\nCatalog · Outbox · user_taste · Stats")]

  edge --> sec_adm
  edge --> sec_app
  sec_adm --> statekv
  sec_app --> statekv
  sec_adm --> rl
  sec_app --> rl
  rl --> c_auth
  rl --> c_cat
  rl --> c_int
  rl --> c_adm
  rl --> c_wh

  c_auth --> statekv
  c_auth --> s_cat
  c_cat --> s_cat
  c_cat --> s_rank
  c_cat --> s_search
  c_int --> statekv
  c_int --> s_store
  c_adm --> s_cat
  c_adm --> s_store
  c_adm --> s_health
  c_wh --> s_store
  c_wh --> s_health
  c_wh -->|"POST /webhook/lake/aggregate"| lake

  statekv --> valkey[("Aiven Valkey\nv4: Cache + state: TTL")]
  s_cat --> valkey
  s_cat --> pg
  s_cat --> outbox
  c_int --> tel
  s_rank --> recombee["Recombee"]
  s_rank --> pg
  s_search --> algolia["Algolia"]
  s_store --> inngest["Inngest / Neon / ImageKit"]

  outbox --> pg
  outbox --> kafka[("Aiven Kafka\n3 Topics")]
  tel --> kafka
  kafka --> mail
  kafka --> lake
  mail --> resend["Resend Custom Domain"]
  lake -->|"one-melody-lake"| neonlake[("Neon Lake Bucket")]
  lake --> pg
  lake --> recombee
  lake --> algolia
```

</details>

**Responsibilities:** Exposes 28 controllers (`201` handler methods / `216` HTTP route mappings) spanning listener endpoints (`/api/**`, `/auth/**`), admin routes (`/admin/**`), internal media and lake webhooks (`/webhook/**`), and 5 Spring Boot Actuator endpoints (`/actuator/health`, `/liveness`, `/readiness`, `/info`, `/metrics`).

**Architectural Decisions:**
- **Java 21 Virtual Threads:** Allows standard blocking JPA and JDBC code to scale under concurrent I/O without reactive complexity.
- **Database Sleep & Quota Protection:** `HikariCP` runs with `minimum-idle: 0` and `keepalive-time: 0`, `open-in-view: false`, disabled DB/mail/disk health probes, and hourly lake rollups—leaving PostgreSQL idle most of the time.
- **Valkey Ephemeral State vs Cache:** `StateKv` (`state:` keys) fails closed on auth/session/blacklist lookups so revoked tokens never succeed, whereas `RedisConfig` (`v4:` cache) fails open to PostgreSQL and `UserProgressApiService` (`30 d` TTL) degrades gracefully on read/write errors.
- **Hybrid Recommendation Re-Ranking:** `RecommendationRankingEngine` blends Recombee candidate rankings with `user_taste` profiles, acoustic similarity, genre preferences, and per-artist/per-album diversity caps.

### Admin Control Plane · `coreEngine/.../Admin`

**Responsibilities:** Houses catalog CRUD, job orchestration, catalog health diagnostics, shorts moderation, user/session administration, listening analytics, and webhook handlers (`/webhook/job/*`, `/webhook/delete/*`, `/webhook/short/*`, `/webhook/telemetry/heartbeat`, and `POST /webhook/lake/aggregate`).

**Architectural Decisions:**
- **Consolidated Deployment:** Migrated from a legacy Django service directly into `coreEngine` while preserving existing URL and JSON contracts.
- **Isolated Security Chain:** [`AdminSecurityConfig.java`](coreEngine/src/main/java/me/one_org/melody/Admin/Auth/AdminSecurityConfig.java) enforces an `@Order(1)` filter chain validating Valkey-persisted admin OTP sessions (`7 d` sliding access / `30 d` refresh via `StateKv`) or constant-time service API keys (`ADMIN` / `SUPER_ADMIN`).
- **In-Memory Pipeline Heartbeat:** `SystemHealthService` caches incoming 60-second heartbeats in an `AtomicReference` (150 s TTL) with fallback `/health` probing, avoiding external cache writes.

### Media Pipeline & Cron Scheduler · `audioProcessing/`

![Media Pipeline Architecture](assets/diagrams/03-media-pipeline.svg)

<details>
<summary>Mermaid source — Media Pipeline</summary>

```mermaid
flowchart LR
  ev["Inngest Event\naudio/fetchjob"] --> fetch["fetch-job\nGET /webhook/job/id"]
  fetch --> orch["transcode-song\nConcurrency Limiter"]
  orch --> a["transcode-audio\nAAC 128/240/320"]
  orch --> v["transcode-video\nH.264 360p-1080p"]
  orch --> c["transcode-canvas\n720x1280 Loop"]
  orch --> f["extract-features\nBPM · Loudness · Energy"]
  a --> shaka["Shaka Packager\nHLS + DASH"]
  v --> shaka
  shaka --> s3[("Neon Prod Bucket\naudios/ & videos/")]
  c --> ik[("ImageKit CDN\ncanvas MP4")]
  a --> done["POST /webhook/job/id/transcoded"]
  v --> done
  c --> done
  f --> done
  done --> rec["saveInRecombee"]
  rec --> alg["saveInAlgolia"]
  alg --> fin["POST /finalize\nPublish Song & Purge Temp"]
  hw["Hardware Probe\nVideoToolbox · NVENC · QSV · AMF · VA-API"] -.-> a
  hw -.-> v
  hw -.-> c

  cron["Inngest Cron\nTZ=UTC 5 * * * *"] --> lh["lake-hourly\nUp to 6 Rounds"]
  lh -->|"POST /webhook/lake/aggregate"| core["Core API\nHourlyAggregator"]
```

</details>

**Responsibilities:** Express 5 service (`:5010`) exposing `/api/inngest` (17 registered Inngest functions), `/health`, and API-key-protected `/api/jobs/:jobId/cancel` and `/cleanup` endpoints to transcode songs/shorts, execute distributed deletion workflows (Algolia → Recombee → ImageKit → Neon Object Storage), and trigger the hourly `lake-hourly` cron (`TZ=UTC 5 * * * *`) against `coreEngine`.

**Architectural Decisions:**
- **Durable Step Execution:** Inngest checkpoints every stage so container restarts resume from the last completed step rather than restarting encoding.
- **External Wake-Up for Lake Rollups:** Because Render free-tier instances sleep after 15 minutes of HTTP inactivity, running `lake-hourly` as an Inngest cron wakes `coreEngine` reliably every hour (looping up to 6 rounds of 500 files when catching up on backlog).
- **Direct CLI Invocation:** Executes static `ffmpeg`, `ffprobe`, and `packager` binaries directly via Bun child processes for explicit flag control and testability.

### Event, Lake & Mail Pipeline · `coreEngine/.../Lake`, `.../Activity`, `.../Mail`, `.../Events/Kafka`

![Kafka Outbox, Data Lake, and Consumer Pipeline](assets/diagrams/04-kafka-pipeline.svg)

<details>
<summary>Mermaid source — Event, Lake & Mail Pipeline</summary>

```mermaid
flowchart LR
  pg[("Postgres\noutbox_events")] --> relay["OutboxRelay\nBatch 200 · SKIP LOCKED"]
  wake["OutboxWakeup.Signal\n+ 6h Safety Sweep"] --> relay
  relay --> email[("notification.email.v1")]
  relay --> act[("activity.v1")]
  tel["TelemetryProducer\nAvro Fire-and-Forget"] --> act
  email --> mail["EmailConsumer\nCaffeine 24h Dedupe"]
  mail --> prov["Resend Custom Domain\nSMTP · SES · Log"]
  mail -.->|"3 retries exhausted / 401"| drop["mail.dropped\nNo DLQ for Expired OTPs"]
  act --> arch["LakeArchiver (melody-archive)\n5m / 5000 / Hour Flush"]
  arch -->|"commit offset after upload"| lake[("one-melody-lake\nJSONL.gz per Hour")]
  cron["Inngest lake-hourly\n:05 UTC Cron"] --> agg["HourlyAggregator\nAdvisory Lock · lake_watermark"]
  lake --> agg
  agg --> stats[("One Hourly Postgres Tx\nstreams · user_taste · song_timeline · daily")]
  agg --> ext["Post-Commit Batch Sync\nRecombee & Algolia"]
  relay -.->|"after 5 attempts"| dlq[("pipeline.dlq.v1")]
```

</details>

**Responsibilities:** Processes `notification.email.v1` and `activity.v1` inside `coreEngine` (toggleable via `KAFKA_CONSUMERS_ENABLED`, `OUTBOX_RELAY_ENABLED`, and `LAKE_ARCHIVER_ENABLED`) to drive transactional email, raw lake archiving, hourly analytical aggregation, `user_taste` taste modeling, and batched search/recommendation syncs.

**Architectural Decisions:**
- **3-Topic Consolidation:** Consolidated earlier standalone Kafka Streams and Bun mail-worker services into `activity.v1`, `notification.email.v1`, and `pipeline.dlq.v1` using Avro `TopicRecordNameStrategy`.
- **Lake First, Hourly Postgres Rollups:** `LakeArchiver` (`melody-archive` consumer group) is the sole `activity.v1` consumer. It buffers partition batches and writes gzipped JSON Lines (`p{partition}-{firstOffset}.jsonl.gz`) to `one-melody-lake`, committing offsets only after upload succeeds (`AckMode.MANUAL`) and seeking back on failure. `HourlyAggregator` acquires a Postgres advisory lock, seeds `lake_watermark` from legacy offsets if needed, deduplicates retried `event_id`s within a run, and commits stream counts, analytics tables, `user_taste`, and the new watermark in one hourly transaction before syncing Recombee and Algolia.
- **Post-Commit Outbox Wake-Up:** `OutboxRelay` triggers via `OutboxWakeup.Signal` immediately after database commits rather than polling Postgres.
- **Resend Custom-Domain Delivery:** `EmailConsumer` dispatches via [`MailProviders.java`](coreEngine/src/main/java/me/one_org/melody/Mail/MailProviders.java) (`resend` primary, `smtp`, `ses`, `log`), masks logged recipients (`a***@domain`), never logs OTP bodies, retries 3 times (`5 s`, `10 s`, `20 s`), and drops stale failed OTPs (`mail.dropped`) instead of clogging `pipeline.dlq.v1`.

### Web Player · `audioFrontend/`

![Web Player Architecture](assets/diagrams/05-web-player.svg)

<details>
<summary>Mermaid source — Web Player</summary>

```mermaid
flowchart TB
  pages["Next.js 16 App Router\nHome · Search · History · Library · Shorts · OG"] --> rq["TanStack Query\nServer Data Cache"]
  pages --> store["Redux Toolkit\nPlayer · Queue · Auth · UI"]
  pages --> recent["Device Recently Played\nlocalStorage (50 Max)"]
  store -->|"record play"| recent
  rq --> api["Axios API Client\nHttpOnly Cookies + X-Melody-Client\nSerialized 401 Refresh"]
  store --> api
  api --> core["Core API"]
  store --> hls["hls.js & Shaka Player"]
  hls --> cdn[("Neon Object Storage\nHLS & DASH Segments")]
  store --> canvas["Canvas Video Loop"]
  canvas --> ik[("ImageKit CDN")]
  store --> tel["Listen Tracker"]
  tel --> api
```

</details>

**Responsibilities:** Browser streaming client built with Next.js 16 and React 19, providing adaptive playback, lyrics synchronization, shorts browsing, user playlists, device-local recently played history (last 50 tracks in `localStorage`), and public Open Graph share pages + mobile deep-link manifests (`/.well-known/apple-app-site-association`, `/.well-known/assetlinks.json`).

**Architectural Decisions:** Separates server-state caching (TanStack Query) from high-frequency player/queue state (Redux Toolkit), locks auth tokens in `HttpOnly` cookies with serialized `401` refreshes, persists recently played tracks locally instead of hitting server DB tables, and streams media directly from object storage and ImageKit.

### Admin Dashboard · `adminFrontend/`

![Admin Dashboard Architecture](assets/diagrams/06-admin-dashboard.svg)

<details>
<summary>Mermaid source — Admin Dashboard</summary>

```mermaid
flowchart TB
  pages["Admin App Router\nSongs · Artists · Playlists · Jobs · Shorts · Users · Health"] --> table["TanStack Table\nServer Filters & CSV Export"]
  pages --> forms["React Hook Form + Zod\nTyped Destructive Confirmations"]
  table --> rq["TanStack Query"]
  forms --> rq
  rq --> api["adminFetch\nValkey-Backed Session Cookie"]
  api --> admin["Core API /admin/**"]
  forms -->|"presigned PUT"| s3[("Neon Temp Bucket")]
  pages -->|"jobs page, visible tab only"| poll["Visibility-Aware Polling"]
  poll --> api
```

</details>

**Responsibilities:** Operations dashboard for catalog management, upload job DAG/waterfall visibility, catalog health remediation, shorts moderation, and account/session administration.

**Architectural Decisions:** Uses server-filtered TanStack Tables, Zod schema validation with typed confirmation prompts for destructive operations, direct presigned PUT uploads to `one-melody-temp`, Valkey-backed admin session cookies, and visibility-aware job polling.

### Mobile App · `audioApp/`

![Mobile App Architecture](assets/diagrams/07-mobile-app.svg)

<details>
<summary>Mermaid source — Mobile App</summary>

```mermaid
flowchart TB
  screens["Expo Router Screens\nHome · Search · Library · Shorts · Now Playing"] --> store["Redux Toolkit\nAuth · Player · Queue"]
  screens --> rq["TanStack Query\nAsyncStorage Persisted Cache"]
  store --> player["Player Service\nTransition · Crossfade · Sleep Timer"]
  player --> local["PlayerStore (AsyncStorage)\nLast Song · Position · 50 Recently Played"]
  player --> pool["Pooled expo-audio\nGapless Next-Track Preload"]
  pool --> cdn[("Neon Object Storage\nHLS Streams")]
  player --> lock["Lock-Screen Media Controls"]
  player --> tracker["Listen Tracker"]
  tracker --> tq["Device Telemetry Queue\nUUID v7 Local Persistence"]
  tq -->|"batches of 50, retry online"| api["API Client\nBearer JWT"]
  api --> core["Core API"]
  rq --> api
```

</details>

**Responsibilities:** Native iOS and Android client (Expo SDK 58 / React Native 0.88) featuring gapless audio playback, crossfade, lock-screen controls, shorts, canvas backgrounds, device-local recently played history, and offline-resilient home caching.

**Architectural Decisions:** Preloads upcoming tracks using a pooled `expo-audio` instance manager with unit-tested transition math, persists home caches and the last 50 played tracks in `AsyncStorage` (`PlayerStore`), and queues offline telemetry events locally with UUID v7 keys for batched delivery.

---

## 🌐 Infrastructure, Secrets & Deployment

All cloud compute, frontends, object storage, and secret bindings are defined declaratively:

- **Terraform Compute & Hosting (`infra/environments/hosting/`):**
  - **Render (`render.tf`):** Provisions `one-melody-core` (`coreEngine/Dockerfile`) and `one-melody-processing` (`audioProcessing/Dockerfile`) in the `singapore` region with `auto_deploy_trigger = "checksPass"` (redeploying only after GitHub Actions pass) and path-filtered builds. `one-melody-core` binds custom domains (`api-one-melody.one-org.me`, `api-admin-one-melody.one-org.me`) for shared `.one-org.me` `HttpOnly` auth cookies and mounts the Aiven Kafka CA at `/etc/secrets/ca.pem`.
  - **Vercel (`vercel.tf`):** Manages `audioFrontend` and `adminFrontend`, syncing environment variables from Infisical `prod` (`/web`, `/admin`) and gating builds with `ignore_command = "git diff --quiet HEAD^ HEAD -- ."`.
- **Terraform Object Storage (`infra/environments/neon/`):**
  - Provisions Neon project `one-melody` (`aws-ap-southeast-1`) with **3 buckets** and scoped `one-melody-services` S3 credentials accessed via path-style endpoints (`AWS_ENDPOINT_URL_S3` + `forcePathStyle = true`):
    1. `one-melody-temp` (private): staged presigned PUT raw uploads.
    2. `one-melody-production` (`public_read`): public HLS/DASH audio & video stream segments.
    3. `one-melody-lake` (private): raw activity data lake storing hourly gzipped JSON Lines event archives.
- **Centralized Secrets (`Infisical Cloud EU`):**
  - Holds all `dev` and `prod` configuration across `/core`, `/processing`, `/web`, `/admin`, `/mobile`, and `/terraform`.
  - Production containers authenticate at boot using Universal Auth machine identities in `entrypoint.sh` (failing closed if auth fails), while local runs use `dev_run.sh` and `production_run.sh` wrappers.
- **Minimal Multi-Stage Docker Images:**
  - `coreEngine/Dockerfile` compiles the JAR and uses `jdeps` + `jlink` to assemble a stripped Alpine Java 21 runtime + Infisical CLI running as non-root `USER app`.
  - `audioProcessing/Dockerfile` bundles TypeScript into a single Bun executable alongside static `ffmpeg`/`ffprobe` 7.1, Shaka Packager 3.9.3, and the Infisical CLI.

---

## 🔬 Engineering Deep Dives

### 1. Adaptive Media Upload & Packaging Pipeline

**Problem:** Raw user/admin uploads vary widely in codec, resolution, and integrity. Listeners across varying network conditions require adaptive streaming, while broken uploads must fail before catalog publication.

**Approach:** An [Inngest](https://www.inngest.com/) workflow orchestrates durable, retryable steps inside `audioProcessing/`, while `coreEngine` owns job state transitions and final publication.

![Upload and Transcode Sequence](assets/diagrams/08-upload-sequence.svg)

<details>
<summary>Mermaid source — Upload & Transcode Sequence</summary>

```mermaid
sequenceDiagram
  autonumber
  participant UI as Admin Dashboard
  participant CoreAPI as Core API
  participant TempBucket as Neon Temp Bucket
  participant Inngest as Inngest Cloud
  participant Pipeline as Media Pipeline
  participant ProdBucket as Neon Prod Bucket
  participant ImageKit as ImageKit CDN

  UI->>CoreAPI: Create upload job with metadata and clip range
  CoreAPI-->>UI: Return presigned PUT URLs
  UI->>TempBucket: PUT raw audio, video, and cover files
  CoreAPI->>Inngest: Emit audio/fetchjob event
  Inngest->>Pipeline: Invoke fetch-job
  Pipeline->>CoreAPI: GET /webhook/job/id
  Pipeline->>Pipeline: Fan out audio, video, canvas, and feature tasks
  Pipeline->>TempBucket: Stream download source assets
  Pipeline->>ProdBucket: Upload HLS and DASH audio and video ladders
  Pipeline->>ImageKit: Upload 9:16 looping canvas clip
  Pipeline->>CoreAPI: POST /webhook/job/id/transcoded
  Pipeline->>CoreAPI: Index item in Recombee and Algolia
  Pipeline->>CoreAPI: POST /webhook/job/id/finalize
  CoreAPI->>CoreAPI: Publish Song row, purge temp files, mark COMPLETED
```

</details>

**Parallel Transcoding & Analysis Tasks:**

| Task | Output | Processing Details | Storage Target |
|---|---|---|---|
| **Audio** | Adaptive audio streams | 3 AAC renditions (`128 / 240 / 320 kbps`, 44.1 kHz stereo) packaged by **Shaka Packager** into HLS (`master.m3u8`) and DASH (`master.mpd`) with 4 s segments | `one-melody-production/audios/<songId>/` → `songs.song_key` |
| **Music Video** | Adaptive video streams | H.264 ladder (`1080p / 720p / 480p / 360p`, capped at `720p` default and never upscaled) + shared AAC track packaged via Shaka | `one-melody-production/videos/<songId>/` → `songs.full_video_key` |
| **Canvas** | Silent looping visual | Trims admin-defined range (15 s default), strips audio, crops to portrait `720×1280` (`800 kbps`, `+faststart`) | ImageKit `/songs/videos/<songId>_canvas.mp4` → `songs.video_key` |
| **Audio Features** | Tempo, loudness, energy, valence, danceability | Decodes first 60 s to mono PCM, extracts BPM via `music-tempo`, measures EBU R128 loudness via FFmpeg, and derives heuristic scores (non-fatal) | `songs` columns + Recombee item properties |

**Design Rationale:**
- **Early Validation:** `ffprobe` checks existence, streams, and duration upfront; malformed media triggers `NonRetriableError` immediately.
- **Hardware Acceleration & Throttling:** Probes for VideoToolbox, NVENC, QSV, AMF, or VA-API before falling back to `libx264`, while `CONCURRENT_TRANSCODING_LIMIT` protects memory/CPU headroom.
- **Pre-Publish Indexing & Cleanup:** Items index into Recombee and Algolia before `/finalize` marks the song active; every step subscribes to `audio/job.cancel`, and dedicated deletion chains remove assets across Algolia, Recombee, ImageKit, and Neon Object Storage.

### 2. Lake-Backed Play Counting & Real-Time Event Pipeline

**Problem:** Writing a PostgreSQL row for every single play and skip increased database write pressure, coupled analytics latency to request paths, and forced heavy `user_history` scans for recommendations and trending queries.

**Approach:** Decouple ingestion from PostgreSQL aggregation via Kafka and a private object-storage lake:
- **Transactional Outbox:** State changes (favourites, playlist edits, artist follows, signups) commit `outbox_events` in the same PostgreSQL transaction; `OutboxRelay` claims batches via `FOR UPDATE SKIP LOCKED` and marks rows `sent` only upon broker acknowledgement.
- **Archive First, Roll Up Hourly:** `LakeArchiver` writes `activity.v1` events to `one-melody-lake` (`jsonl.gz`) and commits offsets only after upload succeeds. Once an hour (`lake-hourly`), `HourlyAggregator` takes a PostgreSQL advisory lock, reads offsets above `lake_watermark`, deduplicates retried `event_id`s within the run, and atomically updates `song_metadata.total_streams`, `song_timeline`, `song_listen_daily`, `song_quality_daily`, `user_taste`, and the watermark before batch-syncing Recombee and Algolia.
- **Device-Local Listening History:** `V27` dropped `user_history`; recently played tracks live on client devices (`localStorage` on web, `AsyncStorage` on mobile), while server recommendations read compact `user_taste` rows and trending ranks from `song_listen_daily`.
- **Schema Governance:** Avro contracts in `communication/` are validated in CI against committed snapshots using `SchemaCompatibility` (`BACKWARD` rule).

### 3. Cost & State Optimization (~90% Redis Command Reduction)

**Problem:** Under earlier usage-billed Redis hosting, continuous background list polling and frequent status refreshes generated ~500k commands in two weeks (~50k/day) with minimal live traffic.

**Root Causes & Fixes:**
- **Eliminated Polling Workers:** Replaced 4 s mail worker loops with in-process Kafka consumers (`EmailConsumer`) and removed the redundant cancellation polling worker (handled natively by Inngest `cancelOn`).
- **Memory for Per-Instance State:** Moved rate limiters and pipeline heartbeats (`SystemHealthService` `AtomicReference`) into memory, and restricted admin job polling to visible browser tabs.
- **TTL Keys for Ephemeral State:** OTPs, user & admin sessions, refresh token rotation grace windows, the JWT blacklist, and playback progress live in **Aiven Valkey** under `state:` keys (`StateKv`), expiring automatically with zero database cleanup cron jobs.
- **Poll-Free Database Hygiene:** Switched `OutboxRelay` to post-commit `OutboxWakeup.Signal` triggers with a 6-hour safety sweep, disabled periodic Hikari keepalives and Actuator DB checks, and moved per-play DB writes to once-hourly `HourlyAggregator` batches.

**Outcome:** Reduced Redis command volume by **~90% (~50k → ~4k commands/day)**. Aiven PostgreSQL holds durable records and hourly analytics; Aiven Valkey holds the `v4:` cache and `state:` TTL store; Neon Object Storage holds media and raw activity history.

### 4. Passwordless Multi-Client Security

- **Rate-Limited Email OTP:** Issues 10-minute verification codes (5-attempt cap, 60 s resend cooldown) protected by per-IP rate limiters, exchanging verified codes for short-lived sessions.
- **Dual Transport Strategy:** Mobile apps send `Authorization: Bearer` JWTs; web apps rely on **`HttpOnly` cookies** paired with CORS-preflighted `X-Melody-Client` headers, preventing XSS token access and cross-site form submissions without separate CSRF tokens.
- **Session Management & Hashed Secrets:** Per-device sessions are trackable and revocable in Aiven Valkey (7-day TTL, extended on refresh); refresh tokens rotate on use with a grace window for lost responses (`RotatedTokenStore`); logout blacklists active JTIs in Valkey until token expiry. OTPs, admin tokens, and refresh tokens are stored strictly as SHA-256 hashes and verified in constant time; auth fails closed if Valkey is unreachable.
- **Admin Isolation:** `/admin/**` and `/webhook/**` execute behind an `@Order(1)` Spring Security chain backed by Valkey-stored admin OTP sessions or service API keys.

### 5. Native-Grade Playback & Offline Resilience

- **Gapless Playback & Crossfade:** Pooled `expo-audio` instances preload upcoming tracks and execute transitions via pure, unit-tested crossfade calculations.
- **Offline Telemetry Persistence:** Interactions receive UUID v7 IDs locally and flush in batches of up to 50 with duplicate suppression and automatic single-request fallback.
- **Instant Hydration & Device History:** Persisted home caches and the last 50 played tracks (`AsyncStorage` / `localStorage`) render immediately offline while SSE streams fresh home sections asynchronously.

### 6. CI/CD, Infrastructure as Code & Release Safety

- **Path-Filtered CI ([`work.yml`](.github/workflows/work.yml)):** Detects modified subprojects via `dorny/paths-filter` and runs only affected builds and test suites.
- **CI-Gated Deployments:** Render builds and promotes `one-melody-core` and `one-melody-processing` exclusively when GitHub checks pass (`checksPass`); failed checks leave running containers undisturbed.
- **Observability Readiness:** Runtime diagnostics rely on Render service logs, Micrometer counters (`mail.*`, `audio.processing.heartbeats.received`, `lake.*`), and the admin health monitor; alert rule definitions are maintained in `infra/observability/`.

---

## 🧰 Tech Stack

| Layer | Technologies |
|---|---|
| **Backend** | Java 21, Spring Boot 4.1.2 (Web, Security, Data JPA, JDBC, Kafka, Actuator), Bun 1.3, TypeScript, Express 5 |
| **Streaming, Events & Lake** | Apache Kafka (Aiven), Confluent Schema Registry, Apache Avro, Spring Kafka, Transactional Outbox, Neon Private Data Lake (`jsonl.gz`) |
| **Media & Workflows** | FFmpeg / FFprobe 7.1, Shaka Packager 3.9.3, HLS / DASH, Hardware Encoders (`VideoToolbox`, `NVENC`, `QSV`, `AMF`, `VA-API`), Inngest |
| **Data, Cache & Search** | PostgreSQL (Aiven), Flyway (`V1`–`V27`), Aiven Valkey (Redis-compatible cache + `state:` TTL store), Neon Object Storage (3 buckets), ImageKit CDN, Algolia, Recombee |
| **Email** | Resend HTTP API (verified custom domain), SMTP, AWS SES adapters |
| **Web & Admin** | Next.js 16.2, React 19, Tailwind CSS 4, TanStack Query & Table, Redux Toolkit, React Hook Form, Zod, `hls.js`, `shaka-player` |
| **Mobile** | React Native 0.88, Expo SDK 58, Expo Router, `expo-audio`, `expo-video`, `AsyncStorage` |
| **Infrastructure & CI** | Render, Vercel, Neon Object Storage, Infisical, Terraform, Docker, GitHub Actions |
| **Testing & Tooling** | JUnit 5, Testcontainers (PostgreSQL, Redpanda, Valkey), Bun Test, Jest, Playwright, Biome |

---

## 🧪 Verification & Test Coverage

| Module | Automated Coverage |
|---|---|
| **Core API (`coreEngine/`)** | 76 test suites (including 30 integration tests): security chains, Valkey auth/session/progress stores (`TestValkey`), lake archiver & hourly aggregator (`HourlyAggregatorIT`), `UserTaste`, ranking engine, admin catalog/jobs/webhooks/analytics against Testcontainers PostgreSQL, and Kafka outbox/mail flows against Redpanda |
| **Event Contracts (`communication/`)** | Avro `BACKWARD` compatibility verification against committed snapshots, outbox payload serialization, and UUID v7 generation |
| **Media Pipeline (`audioProcessing/`)** | 8 Bun test suites: FFmpeg/Shaka transcoding, media validation, hardware-encoder detection, heuristic audio feature extraction, shorts processing, lyrics parsing, API key auth, and concurrency limiting |
| **Mobile App (`audioApp/`)** | 8 Jest test suites covering Redux queue actions/slices, gapless playback math, crash reporting, and the offline telemetry queue |
| **Web & Admin (`audioFrontend/`, `adminFrontend/`)** | TypeScript type checks + Next.js production builds in CI; Playwright E2E smoke suite with mocked API fixtures in `adminFrontend` |

---

## 🚀 Local Setup

**Prerequisites:** Java 21, Bun 1.3+, Node 20+, Docker (for local Inngest dev server and Testcontainers), FFmpeg, Shaka Packager (`packager`), and Infisical CLI access to dev cloud services (Aiven PostgreSQL, Kafka, and Valkey; Neon Object Storage).

```bash
# 1. Authenticate with Infisical Cloud EU (see infra/SECRETS.md)
brew install infisical/get-cli/infisical
infisical login --domain=https://eu.infisical.com

# 2. Apply Flyway migrations
./migration/dev_run.sh

# 3. Start local Inngest dev server (http://localhost:8288)
docker compose up -d

# 4. Install shared Avro contracts once, then start each service in its own terminal
./mvnw -q -am -pl coreEngine install -DskipTests
./coreEngine/dev_run.sh                                     # Core + Admin API
cd audioProcessing && bun install && ./dev_run.sh           # Media pipeline (:5010)
cd audioFrontend && bun install && ./dev_run.sh             # Web player (:3000)
cd adminFrontend && bun install && ./dev_run.sh             # Admin dashboard (:3001)
cd audioApp && npm install && ./dev_run.sh                  # Mobile client
```

```bash
# Test suites
./mvnw -pl coreEngine -am test                              # Core + communication (Testcontainers require Docker)
cd audioProcessing && bun test                              # Media pipeline (requires ffmpeg + packager)
cd audioApp && npm test                                     # Mobile unit tests
cd adminFrontend && bun run test:e2e                        # Admin Playwright smoke tests
```

> All JVM modules build from the repository root via `./mvnw` so `coreEngine` resolves generated Avro classes from `communication/`.

---

## 📂 Repository Layout

```text
coreEngine/                Core + Admin Spring Boot API, Kafka outbox/mail, Lake archiver & aggregator
communication/             Shared Apache Avro event schemas and topic registry
audioProcessing/           Bun + Express + Inngest + FFmpeg/Shaka media pipeline & hourly lake cron
audioFrontend/             Next.js 16 listener web player
adminFrontend/             Next.js 16 admin operations dashboard
audioApp/                  Expo SDK 58 / React Native mobile client
migration/                 Flyway PostgreSQL schema migrations (V1-V27)
infra/                     Terraform (hosting, neon), Kafka topic registry, secrets & alert docs
assets/docs/architecture/  AST-based interactive architecture map generator
assets/diagrams/           Rendered SVG architecture diagrams used in documentation
assets/design/             HTML/PNG design references across web, mobile, and admin UIs
```

### Deeper Documentation

| Topic | Document |
|---|---|
| Event pipeline, data lake, topics, outbox, and Kafka runbook | [`infra/kafka/README.md`](infra/kafka/README.md) |
| Infisical secrets layout, machine identities, and rotation | [`infra/SECRETS.md`](infra/SECRETS.md) |
| Terraform environments (`hosting`, `neon`) and limits | [`infra/README.md`](infra/README.md) |
| Alert definitions and metrics guide | [`infra/observability/README.md`](infra/observability/README.md) |
| Interactive code-level architecture map generator | [`assets/docs/architecture/README.md`](assets/docs/architecture/README.md) |

---

## 📚 Key Engineering Outcomes & Design Principles

- **Storage Tiering by Access Pattern:** Routing ephemeral TTL state (`state:`) and caches (`v4:`) to Aiven Valkey, raw clickstream logs to a private Neon Object Storage lake (`one-melody-lake`), recently played history to client storage, and hourly aggregated totals to Aiven PostgreSQL keeps every datastore focused on what it handles best.
- **Failure-First Event & Lake Design:** Designing around duplicate deliveries, interrupted transcodes, and upload failures—using transactional outbox rows, manual Kafka offset commits after S3 upload, watermarked hourly rollups, and Inngest checkpoints—ensures safe retries and consistent analytics.
- **Schema & Deployment Safety:** Enforcing Avro `BACKWARD` compatibility tests, Hibernate `validate` mode, path-filtered CI checks, and `checksPass`-gated Render deployments prevents breaking contracts or unstable builds from reaching production.
- **Infrastructure-Backed Testing:** Testcontainers (`PostgreSQL`, `Redpanda`, `Valkey`) and real `ffmpeg`/`packager` binaries catch cold-start producer blocking, TTL edge cases, circular bean regressions, and transcoding issues missed by unit mocks.

## 🗺 Roadmap

- [x] Consolidate async side effects onto 3 Aiven Kafka topics with in-process consumers
- [x] Migrate hosting and storage to Terraform-managed Render, Vercel, Neon Object Storage, and Infisical
- [x] Enable verified custom-domain transactional email delivery via Resend
- [x] Move raw listening events to Neon Object Storage (`one-melody-lake`) with hourly Postgres aggregation and device-local history
- [x] Migrate ephemeral OTP, session, JWT blacklist, and playback progress state to Aiven Valkey TTL keys
- [ ] Re-enable OpenTelemetry distributed tracing and wire Uptrace notification channels
- [ ] Automate Flyway schema migrations inside a gated staging deployment step
- [ ] Surface per-second skip heatmaps and daily quality charts in the admin dashboard
- [ ] Add encrypted offline audio downloads in the mobile client

---

<div align="center">

**Karan Kumar** · B.Tech Electronics & Communication Engineering, NIT Silchar

[GitHub](https://github.com/karankumar786786) · [LinkedIn](https://www.linkedin.com/in/karan-saw-75a3b8391/)

</div>
