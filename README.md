<div align="center">

# One Melody — Distributed Media & Audio Streaming Platform

**Production-grade adaptive audio, music video, and short-form media streaming platform**
built on a Java 21 / Spring Boot 4.1 core API, an Inngest + FFmpeg / Shaka Packager media
transcoding pipeline, an Avro-backed Kafka event pipeline, cross-platform web, mobile, and
admin clients, and custom-domain transactional email delivery—provisioned via Terraform and
deployed across Render, Vercel, Aiven, Neon Object Storage, Upstash, Infisical, and Resend.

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
playback, CPU-intensive media transcoding, duplicate-safe real-time analytics, and
personalized discovery across web, mobile, and administrative control planes.

The architecture solves three core distributed-systems challenges:
- **Adaptive Media Delivery:** Converting raw audio and video uploads into multi-bitrate HLS and DASH streams, looping vertical canvases, and extracted acoustic features with durable, step-level retries.
- **Eventually Consistent, Idempotent Eventing:** Processing high-volume playback, skip, and engagement telemetry off request threads without losing events or double-counting streams across retries and broker outages.
- **Cost-Efficient Multi-Cloud Operations:** Consolidating redundant services, eliminating background polling loops across Redis and PostgreSQL, and managing multi-provider infrastructure and secrets through Terraform and Infisical.

| Dimension | Specification |
|---|---|
| **Architecture** | 2 decoupled backend services (`coreEngine`, `audioProcessing`) + 3 client applications (`audioFrontend`, `adminFrontend`, `audioApp`) |
| **Codebase Scope** | Java 21 & TypeScript monorepo; 1,100+ commits; 25 versioned Flyway migrations (`V1`–`V25`) |
| **API Surface** | 202 controller handler methods (217 HTTP route mappings): 104 listener/auth/shorts, 97 admin, 16 webhooks + 5 Actuator endpoints |
| **Event Contracts** | 16 Avro schemas compiled into shared module `communication/`, enforced by CI `BACKWARD` compatibility snapshot tests |
| **Verification** | JUnit 5, Spring Boot integration & Testcontainers (PostgreSQL, Redpanda), Bun test, Jest, Playwright E2E |
| **Production Stack** | Render (`one-melody-core`, `one-melody-processing`), Vercel (`audioFrontend`, `adminFrontend`), Aiven (PostgreSQL & Kafka), Upstash Redis (cache), Neon Object Storage, ImageKit CDN, Inngest Cloud, Infisical, Resend |

---

## ✨ Key Engineering Highlights

- **Adaptive Transcoding & Packaging Pipeline:** Transforms uploaded media into 3 AAC audio tiers (`128 / 240 / 320 kbps` HLS + DASH), an H.264 video ladder (`360p–1080p`), and portrait canvas loops (`720×1280`), with automatic hardware encoder probing (`VideoToolbox`, `NVENC`, `QSV`, `AMF`, `VA-API`) and Inngest durable execution.
- **Transactional Outbox & Avro Contracts:** Writes domain state mutations and `outbox_events` atomically inside a single PostgreSQL transaction, relays batches via `FOR UPDATE SKIP LOCKED` on post-commit wake-up signals, and verifies `BACKWARD` Avro schema compatibility in CI.
- **Hybrid Recommendation & Ranking Engine:** Combines Recombee collaborative-filtering candidates with a deterministic Java re-ranking scorer weighted by extracted acoustic features (BPM, energy, valence, danceability, loudness), genre preferences, and artist/album diversity caps.
- **Right Store for Each Kind of State:** Removed continuous worker polling (~50k → ~4k Redis commands/day), kept PostgreSQL for durable records, and put short-lived state (OTPs, user and admin sessions, JWT blacklist, playback progress) in Aiven Valkey with per-key TTLs, so it expires on its own with no cleanup jobs.
- **Segregated Multi-Client Security:** Isolates `/admin/**` and `/webhook/**` on an `@Order(1)` Spring Security chain with Redis-backed sessions and constant-time service API keys, while listener clients use Bearer JWTs (mobile) or `HttpOnly` cookies paired with CORS-preflighted `X-Melody-Client` headers (web).
- **Custom-Domain Email Delivery via Resend:** Processes OTP and release notification events asynchronously from Kafka (`notification.email.v1`) via Resend's HTTP API on a verified domain, guarded by Caffeine idempotency caching, exponential backoff, and smart dropping of expired OTPs (`mail.dropped`).
- **Offline-Resilient Playback Clients:** Delivers gapless audio preloading, unit-tested crossfade math, progressive Server-Sent Events (SSE) home streaming with persisted local hydration, and UUID v7-backed batch telemetry queues.

---

## 🎧 Platform Capabilities

### Listener Clients (Web Player & Mobile App)
- **Adaptive Playback:** Bitrate-adaptive HLS/DASH audio and video streaming, gapless track preloading, configurable crossfade, synced lyrics, and multi-device playback position resume.
- **Discovery & Personalization:** Instant search across tracks, artists, playlists, and lyrics (Algolia); onboarding genre/artist selection; personalized feeds, song radio, session radio, and mood radio.
- **Progressive Home Feed:** Streams home-screen sections over SSE as each resolves while hydrating immediately from cached storage when offline.
- **Library & Sharing:** Favourites, followed artists, listening/search history, private or token-shared playlists (saveable and duplicable), and public song share pages with Open Graph metadata and universal/app link manifests.
- **Short-Form Video Feed (Shorts):** Vertical short-form clips linked optionally to catalog tracks, with cursor-based pagination, personalized ranking, likes, reporting, and direct-to-bucket presigned uploads.

### Operations Control Plane (Admin Dashboard)
- **Upload & Pipeline Monitoring:** Direct presigned uploads for audio, video, cover art, and canvas clips; real-time stage progression, duration waterfalls, cancellation, retry, and orphaned-artifact cleanup.
- **Catalog & Health Management:** Full CRUD for songs, artists, playlists, and featured placements using server-filtered TanStack Tables with CSV export, plus automated catalog health diagnostics and one-click re-sync/re-processing.
- **Moderation & Access Control:** User account blocking, demotion, deletion, per-session inspection/revocation, shorts moderation queues, and typed confirmation gates on destructive actions.
- **System Telemetry:** Platform statistics, queue backpressure metrics, and live media-pipeline health tracking.

---

## 🏗 Architecture

![One Melody System Architecture](assets/diagrams/01-system-architecture.svg)

<details>
<summary>Mermaid source — System Architecture</summary>

```mermaid
flowchart LR
  subgraph Clients["Client Applications"]
    app["Mobile App\nExpo / React Native"]
    web["Web Player\nNext.js 16"]
    adminui["Admin Dashboard\nNext.js 16"]
  end

  subgraph CoreSvc["Core Service · Render (coreEngine)"]
    edge1["Render Edge · TLS"]
    sec["Dual Security Chains\nJWT/Cookie | Admin/API Key"]
    api["Listener, Auth & Shorts\n/api/** · /auth/** · SSE"]
    adm["Admin & Webhooks\n/admin/** · /webhook/**"]
    svc["Domain, Ranking & Search\nCatalog · Recombee · Algolia"]
    outbox["OutboxRelay & Telemetry\nSKIP LOCKED · Avro"]
    mail["EmailConsumer\nCaffeine Dedupe"]
    act["LakeArchiver + HourlyAggregator\nBucket, then Hourly Totals"]
  end

  subgraph ProcSvc["Processing Service · Render (audioProcessing)"]
    edge2["Render Edge · TLS"]
    proc["Media Pipeline\nBun + FFmpeg + Shaka"]
  end

  pg[("Aiven PostgreSQL\nPrimary DB + Outbox")]
  kafka[("Aiven Kafka\n3 Topics · Avro")]
  redis[("Upstash Redis\nCache Only")]
  s3[("Neon Object Storage\nHLS / DASH + Temp")]
  ik[("ImageKit CDN\nArt + Canvas")]
  inngest["Inngest Cloud\nWorkflow Engine"]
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
  svc --> redis
  svc --> pg
  svc --> ext
  svc -->|"outbox / telemetry"| outbox
  adm -->|"job events"| inngest
  api -->|"shorts events"| inngest
  outbox -->|"publish"| kafka
  kafka -->|"notification.email.v1"| mail
  kafka -->|"activity.v1"| act
  mail --> resend
  act --> pg
  act --> ext
  inngest -->|"step calls"| edge2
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

**Service Boundary Rationale:** Listener requests are latency-sensitive, whereas media transcoding is CPU- and I/O-intensive. Isolating `coreEngine` (listener API, admin control plane, and Kafka consumers) from `audioProcessing` (FFmpeg/Shaka Packager workers) ensures heavy encoding workloads never impact API or playback latency.

**End-to-End Request Lifecycle:**
1. Render's edge terminates TLS and forwards API traffic to `coreEngine` (`one-melody-core`).
2. Spring Security authenticates either an admin session / service API key (`/admin/**`, `/webhook/**`) or a listener Bearer JWT / `HttpOnly` cookie (`/api/**`).
3. Read-heavy endpoints consult Upstash Redis (`v4:` versioned keys) first and fall back transparently to Aiven PostgreSQL (`HikariCP` + Hibernate/JDBC).
4. Clients never stream media bytes through the API; `coreEngine` returns storage keys so web and mobile players fetch HLS/DASH segments directly from Neon Object Storage and canvases/artwork from ImageKit.
5. State mutations commit alongside `outbox_events` rows in PostgreSQL, while playback telemetry publishes asynchronously to Aiven Kafka for batched consumer processing.

| Module | Stack | Role |
|---|---|---|
| **Core API** (`coreEngine/`) | Spring Boot 4.1.2, Java 21 virtual threads, JPA/JDBC, Spring Security, Spring Kafka | Unified backend: listener API, admin control plane (`/admin/**`), pipeline webhooks (`/webhook/**`), outbox relay, mail & activity consumers |
| **Media Pipeline** (`audioProcessing/`) | Bun 1.3, Express 5, Inngest 4, FFmpeg 7.1, Shaka Packager 3.9.3 | Validates, transcodes, extracts audio features, indexes, publishes, and cleans up media assets |
| **Event Contracts** (`communication/`) | Apache Avro | Shared Avro schemas (16 `.avsc` files), topic registry, and backward-compatibility snapshots |
| **Schema Migrations** (`migration/`) | Flyway + Spring Boot | Single source of truth for PostgreSQL schema evolution (`V1`–`V25`) |
| **Web Player** (`audioFrontend/`) | Next.js 16, React 19, Tailwind CSS 4, TanStack Query, Redux Toolkit, `hls.js`, `shaka-player` | Browser streaming application and public share pages |
| **Admin Dashboard** (`adminFrontend/`) | Next.js 16, React 19, TanStack Query/Table, React Hook Form, Zod | Operations, ingestion monitoring, catalog health, and moderation console |
| **Mobile App** (`audioApp/`) | React Native 0.88, Expo SDK 58, Expo Router, `expo-audio`, `expo-video` | Native iOS and Android streaming client |
| **Infrastructure** (`infra/`) | Terraform (`render`, `vercel`, `neon`, `infisical`), Infisical CLI | Declarative provisioning, secret wiring, Kafka topic spec, and observability rules |

---

## 🧩 Service Architectures

Three foundational modules govern shared contracts and infrastructure across every service:
- **`communication/`:** Centralizes Avro schemas and logical-to-physical Kafka topic mappings ([`Topics.java`](communication/src/main/java/me/oneorg/melody/events/Topics.java)), preventing producer/consumer schema drift.
- **`migration/`:** Owns all PostgreSQL DDL through 25 Flyway migrations. `coreEngine` runs Hibernate with `ddl-auto: validate` so schema mismatches fail fast at startup.
- **`infra/`:** Provisions Render services, Vercel projects/env vars (`environments/hosting/`), and Neon Object Storage buckets/credentials (`environments/neon/`) via Terraform.

### Core API · `coreEngine/`

![Core API Architecture](assets/diagrams/02-core-api.svg)

<details>
<summary>Mermaid source — Core API</summary>

```mermaid
flowchart TB
  client["Web Player · Mobile App · Admin UI"] --> edge["Render Edge · TLS"]

  subgraph CoreEngine["coreEngine · Spring Boot 4.1 (Java 21 Virtual Threads)"]
    subgraph SecurityLayer["Security & Guards"]
      sec_adm["AdminSecurityConfig\nOrder 1 · Sessions & API Keys"]
      sec_app["SecurityConfig\nJWT Bearer · HttpOnly Cookie"]
      rl["In-Memory Rate Limiters\nAuth · Telemetry · Shorts"]
    end

    subgraph Controllers["HTTP & SSE Controllers (27 Classes)"]
      c_auth["Auth & Sessions\n/auth/** · /api/user/sessions"]
      c_cat["Catalog, Home & Search\nSongs · Artists · Playlists · SSE"]
      c_int["Interactions & Shorts\n/api/interaction · /api/shorts"]
      c_adm["Admin Control Plane\n/admin/** (87 Handlers)"]
      c_wh["Pipeline Webhooks\n/webhook/** (14 Handlers)"]
    end

    subgraph Services["Domain & Integration Modules"]
      s_cat["Catalog & User Services\nProgress · History · Playlists"]
      s_rank["Ranking Engine\nAudio Features + Recombee"]
      s_search["Algolia Search Client"]
      s_store["Storage & Media Clients\nS3Clients · ImageKit · Inngest"]
      s_health["SystemHealthService\nIn-Memory Heartbeat (150s)"]
    end

    subgraph EventModules["Kafka & Outbox Modules"]
      outbox["OutboxBridge & OutboxRelay\nSKIP LOCKED · Wakeup Signal"]
      tel["TelemetryProducer\nAvro Fire-and-Forget"]
      mail["EmailConsumer\nResend · SMTP · SES"]
      act["LakeArchiver · HourlyAggregator\nLake Bucket · Hourly Watermark"]
    end
  end

  comm["communication/\n16 Avro Schemas"] -.-> EventModules
  mig["migration/\nFlyway V1-V27"] -.-> pg[("Aiven PostgreSQL\nData · Sessions · Outbox")]

  edge --> sec_adm
  edge --> sec_app
  sec_adm --> rl
  sec_app --> rl
  rl --> c_auth
  rl --> c_cat
  rl --> c_int
  rl --> c_adm
  rl --> c_wh

  c_auth --> s_cat
  c_cat --> s_cat
  c_cat --> s_rank
  c_cat --> s_search
  c_int --> s_cat
  c_int --> s_store
  c_adm --> s_cat
  c_adm --> s_store
  c_adm --> s_health
  c_wh --> s_store
  c_wh --> s_health

  s_cat --> cache[("Upstash Redis\nCache Only")]
  s_cat --> pg
  s_cat --> outbox
  c_int --> tel
  s_rank --> recombee["Recombee"]
  s_search --> algolia["Algolia"]
  s_store --> inngest["Inngest / Neon / ImageKit"]

  outbox --> pg
  outbox --> kafka[("Aiven Kafka\n3 Topics")]
  tel --> kafka
  kafka --> mail
  kafka --> act
  mail --> resend["Resend Custom Domain"]
  act --> pg
  act --> recombee
  act --> algolia
```

</details>

**Responsibilities:** Exposes 27 controllers (`202` handler methods / `217` HTTP route mappings) spanning listener endpoints (`/api/**`, `/auth/**`), admin routes (`/admin/**`), internal media webhooks (`/webhook/**`), and 5 Spring Boot Actuator endpoints (`/actuator/health`, `/liveness`, `/readiness`, `/info`, `/metrics`).

**Architectural Decisions:**
- **Java 21 Virtual Threads:** Allows clean, blocking JPA and JDBC code to scale under concurrent I/O without reactive complexity.
- **Database Sleep & Quota Protection:** `HikariCP` runs with `minimum-idle: 0` and `keepalive-time: 0`, `open-in-view: false`, and disabled DB/mail/disk health probes so idle database compute can scale down cleanly.
- **Atomic Outbox Publishing:** Domain mutations and `outbox_events` rows commit together in PostgreSQL before `OutboxRelay` dispatches to Kafka.
- **Hybrid Recommendation Re-Ranking:** `RecommendationRankingEngine` blends Recombee candidate rankings with acoustic similarity, genre preferences, and per-artist/per-album diversity caps.

### Admin Control Plane · `coreEngine/.../Admin`

**Responsibilities:** Houses catalog CRUD, job orchestration, catalog health diagnostics, shorts moderation, user/session administration, listening analytics, and pipeline webhook handlers (`/webhook/job/*`, `/webhook/delete/*`, `/webhook/short/*`, `/webhook/telemetry/heartbeat`).

**Architectural Decisions:**
- **Consolidated Deployment:** Migrated from a legacy Django service directly into `coreEngine` while preserving existing URL and JSON contracts.
- **Isolated Security Chain:** [`AdminSecurityConfig.java`](coreEngine/src/main/java/me/one_org/melody/Admin/Auth/AdminSecurityConfig.java) enforces an `@Order(1)` filter chain validating Postgres-persisted admin OTP sessions or constant-time service API keys (`ADMIN` / `SUPER_ADMIN`).
- **In-Memory Pipeline Heartbeat:** `SystemHealthService` caches incoming 60-second heartbeats in an `AtomicReference` (150 s TTL) with fallback `/health` probing, avoiding external cache writes.

### Media Pipeline · `audioProcessing/`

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
```

</details>

**Responsibilities:** Express 5 service (`:5010`) exposing `/api/inngest` (16 registered Inngest functions), `/health`, and API-key-protected `/api/jobs/:jobId/cancel` and `/cleanup` endpoints to process songs, process shorts, and run distributed deletion workflows (Algolia → Recombee → ImageKit → Neon Object Storage).

**Architectural Decisions:**
- **Durable Step Execution:** Inngest checkpoints every stage so container restarts resume from the last completed step rather than restarting encoding.
- **Parallel Fan-Out / Fan-In:** Audio, video, canvas, and feature extraction run concurrently via `step.invoke`, bounded by `CONCURRENT_TRANSCODING_LIMIT`.
- **Direct CLI Invocation:** Executes static `ffmpeg`, `ffprobe`, and `packager` binaries directly via Bun child processes for explicit flag control and testability.

### Event & Mail Consumers · `coreEngine/.../Activity`, `.../Mail`, `.../Events/Kafka`

![Kafka Outbox and Consumer Pipeline](assets/diagrams/04-kafka-pipeline.svg)

<details>
<summary>Mermaid source — Kafka Consumers</summary>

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
  act --> arch["LakeArchiver\n5 min / Hourly Flush"]
  arch --> lake[("one-melody-lake\nJSONL.gz per Hour")]
  cron["Inngest lake-hourly\n:05 Every Hour"] --> agg["HourlyAggregator\nWatermark · One Transaction"]
  lake --> agg
  agg --> stats[("streams · user_taste\nsong_timeline · daily stats")]
  agg --> ext["Batched Recombee & Algolia"]
  relay -.->|"after 5 attempts"| dlq[("pipeline.dlq.v1")]
```

</details>

**Responsibilities:** Consumes `notification.email.v1` and `activity.v1` inside `coreEngine` (toggleable via `KAFKA_CONSUMERS_ENABLED` / `OUTBOX_RELAY_ENABLED`) to drive transactional email and the activity lake. `LakeArchiver` is the only `activity.v1` consumer; an hourly Inngest cron runs `HourlyAggregator`, which turns new lake files into stream counts, skip heatmaps, daily quality stats, `user_taste` and batched search/recommendation syncs.

**Architectural Decisions:**
- **3-Topic Consolidation:** Consolidated earlier standalone Kafka Streams and Bun mail-worker services into `activity.v1`, `notification.email.v1`, and `pipeline.dlq.v1` using Avro `TopicRecordNameStrategy`.
- **Post-Commit Wake-Up:** `OutboxRelay` triggers via `OutboxWakeup.Signal` immediately after database commits rather than polling Postgres.
- **Lake First, Hourly Postgres:** Raw events land in a private bucket; Postgres takes one aggregated write per hour. A per-partition offset watermark (`lake_watermark`) makes re-runs and re-written files count nothing twice, and app retries are deduped by event ID within a run. Listening history stays on the device (web localStorage, app MMKV), like Spotify, instead of a server `user_history` table.
- **Resend Custom-Domain Delivery:** `EmailConsumer` dispatches via [`MailProviders.java`](coreEngine/src/main/java/me/one_org/melody/Mail/MailProviders.java) (`resend` primary, `smtp`, `ses`, `log`), masks logged recipients (`a***@domain`), never logs OTP bodies, retries 3 times (`5 s`, `10 s`, `20 s`), and drops stale failed OTPs (`mail.dropped`) instead of clogging `pipeline.dlq.v1`.

### Web Player · `audioFrontend/`

![Web Player Architecture](assets/diagrams/05-web-player.svg)

<details>
<summary>Mermaid source — Web Player</summary>

```mermaid
flowchart TB
  pages["Next.js 16 App Router\nHome · Search · Library · Shorts · Share OG"] --> rq["TanStack Query\nServer Data Cache"]
  pages --> store["Redux Toolkit\nPlayer · Queue · Auth · UI"]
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

**Responsibilities:** Browser streaming client built with Next.js 16 and React 19, providing adaptive playback, lyrics synchronization, shorts browsing, user playlists, and public Open Graph share pages + mobile deep-link manifests (`/.well-known/apple-app-site-association`, `/.well-known/assetlinks.json`).

**Architectural Decisions:** Separates server-state caching (TanStack Query) from high-frequency player/queue state (Redux Toolkit), locks auth tokens in `HttpOnly` cookies with queued `401` refreshes, and streams media directly from object storage and ImageKit.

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
  rq --> api["adminFetch\nPostgres-Backed Session Cookie"]
  api --> admin["Core API /admin/**"]
  forms -->|"presigned PUT"| s3[("Neon Temp Bucket")]
  pages -->|"jobs page, visible tab only"| poll["Visibility-Aware Polling"]
  poll --> api
```

</details>

**Responsibilities:** Operations dashboard for catalog management, upload job DAG/waterfall visibility, catalog health remediation, shorts moderation, and account/session administration.

**Architectural Decisions:** Uses server-filtered TanStack Tables, Zod schema validation with typed confirmation prompts for destructive operations, direct presigned PUT uploads to `one-melody-temp`, and visibility-aware job polling.

### Mobile App · `audioApp/`

![Mobile App Architecture](assets/diagrams/07-mobile-app.svg)

<details>
<summary>Mermaid source — Mobile App</summary>

```mermaid
flowchart TB
  screens["Expo Router Screens\nHome · Search · Library · Shorts · Now Playing"] --> store["Redux Toolkit\nAuth · Player · Queue"]
  screens --> rq["TanStack Query\nAsyncStorage Persisted Cache"]
  store --> player["Player Service\nTransition · Crossfade · Sleep Timer"]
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

**Responsibilities:** Native iOS and Android client (Expo SDK 58 / React Native 0.88) featuring gapless audio playback, crossfade, lock-screen controls, shorts, canvas backgrounds, and offline-resilient home caching.

**Architectural Decisions:** Preloads upcoming tracks using a pooled `expo-audio` instance manager with unit-tested transition math, persists home sections in `AsyncStorage` ahead of live SSE hydration, and queues offline telemetry events locally with UUID v7 keys for batched delivery.

---

## 🌐 Infrastructure, Secrets & Deployment

All cloud compute, frontends, object storage, and secret bindings are defined declaratively:

- **Terraform Compute & Hosting (`infra/environments/hosting/`):**
  - **Render (`render.tf`):** Provisions `one-melody-core` (`coreEngine/Dockerfile`) and `one-melody-processing` (`audioProcessing/Dockerfile`) in the `singapore` region with `auto_deploy_trigger = "checksPass"` (redeploying only after GitHub Actions pass) and path-filtered builds. `one-melody-core` binds custom domains (`api-one-melody.one-org.me`, `api-admin-one-melody.one-org.me`) for shared `.one-org.me` `HttpOnly` auth cookies and mounts the Aiven Kafka CA at `/etc/secrets/ca.pem`.
  - **Vercel (`vercel.tf`):** Manages `audioFrontend` and `adminFrontend`, syncing environment variables from Infisical `prod` (`/web`, `/admin`) and gating builds with `ignore_command = "git diff --quiet HEAD^ HEAD -- ."`.
- **Terraform Object Storage (`infra/environments/neon/`):**
  - Provisions Neon project `one-melody` (`aws-ap-southeast-1`) with private bucket `one-melody-temp`, `public_read` bucket `one-melody-production`, and scoped `one-melody-services` S3 credentials accessed via path-style endpoints (`AWS_ENDPOINT_URL_S3` + `forcePathStyle = true`).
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

### 2. Idempotent Play Counting & Real-Time Event Pipeline

**Problem:** Synchronously updating play counts, skip heatmaps, search rankings, and recommendations inside API requests increases tail latency and risks dropping side effects on process crashes.

**Approach:** Offload side effects to Kafka with end-to-end idempotency:
- **Transactional Outbox:** Mutations (favourites, playlist edits, artist follows, signups) commit `outbox_events` inside the same database transaction; `OutboxRelay` claims batches with `FOR UPDATE SKIP LOCKED` and marks rows `sent` only upon broker acknowledgement.
- **Duplicate-Safe Analytics:** Events go to the lake bucket first. `HourlyAggregator` counts only offsets above its watermark and dedupes retried event IDs, then updates `songs.total_streams`, daily/per-second analytics and `user_taste` in one transaction with the new watermark.
- **Schema Governance:** Avro contracts in `communication/` are validated in CI against committed snapshots using `SchemaCompatibility` (`BACKWARD` rule).
- **Consolidated Topology:** Earlier multi-broker Redpanda topics (17 topics), standalone Kafka Streams services, and a separate Bun mail worker were consolidated into 3 Aiven Kafka topics consumed in-process inside `coreEngine`, preserving durability guarantees with a dramatically smaller operational footprint.

### 3. Cost & Resource Optimization (~90% Redis Command Reduction)

**Problem:** Under the earlier usage-billed Redis plan, continuous background list polling and frequent status refreshes generated ~500k commands in two weeks (~50k/day) with minimal live traffic.

**Root Causes & Fixes:**
- **Eliminated Polling Workers:** Replaced 4 s mail worker loops with in-process Kafka consumers (`EmailConsumer`) and removed the redundant cancellation polling worker (handled natively by Inngest `cancelOn`).
- **Memory for Per-Instance State:** Moved rate limiters and pipeline heartbeats (`SystemHealthService` `AtomicReference`) into memory, and restricted admin job polling to visible browser tabs.
- **TTL Keys for Short-Lived State:** OTPs, user and admin sessions, the JWT blacklist, rotated refresh tokens and playback progress live in Aiven Valkey under `state:` keys (`StateKv`), each with its own TTL. Redis expires them, so the hourly auth-table cleanup jobs and their Postgres tables are gone.
- **Poll-Free Database Hygiene:** Switched `OutboxRelay` to post-commit `OutboxWakeup.Signal` triggers with a 6-hour safety sweep, and disabled periodic Hikari keepalives and Actuator DB checks.

**Outcome:** Reduced Redis command volume by **~90% (~50k → ~4k commands/day)**. PostgreSQL holds durable records only; Valkey holds the cache (`v4:`) and short-lived state (`state:`).

### 4. Passwordless Multi-Client Security

- **Rate-Limited Email OTP:** Issues 10-minute verification codes (5-attempt cap, 60 s resend cooldown) protected by per-IP rate limiters, exchanging verified codes for short-lived sessions.
- **Dual Transport Strategy:** Mobile apps send `Authorization: Bearer` JWTs; web apps rely on **`HttpOnly` cookies** paired with CORS-preflighted `X-Melody-Client` headers, preventing XSS token access and cross-site form submissions without separate CSRF tokens.
- **Session Management & Hashed Secrets:** Per-device sessions are trackable and revocable in Redis (7-day TTL, extended on each refresh); refresh tokens rotate on use with a grace window for lost responses; logout blacklists active JTIs in Redis until the token would have expired anyway. OTPs, admin tokens and refresh tokens are stored only as SHA-256 hashes and verified in constant time. If Redis is down, auth fails closed.
- **Admin Isolation:** `/admin/**` and `/webhook/**` execute behind an `@Order(1)` Spring Security chain backed by separate admin OTP sessions or service API keys.

### 5. Native-Grade Playback & Offline Resilience

- **Gapless Playback & Crossfade:** Pooled `expo-audio` instances preload upcoming tracks and execute transitions via pure, unit-tested crossfade calculations.
- **Offline Telemetry Persistence:** Interactions receive UUID v7 IDs locally and flush in batches of up to 50 with server-side duplicate suppression and automatic single-request fallback.
- **Instant Hydration:** Persisted home query caches render immediately on mobile startup while SSE streams fresh sections asynchronously.

### 6. CI/CD, Infrastructure as Code & Release Safety

- **Path-Filtered CI ([`work.yml`](.github/workflows/work.yml)):** Detects modified subprojects via `dorny/paths-filter` and runs only affected builds and test suites.
- **CI-Gated Deployments:** Render builds and promotes `one-melody-core` and `one-melody-processing` exclusively when GitHub checks pass (`checksPass`); failed checks leave running containers undisturbed.
- **Observability Readiness:** Runtime diagnostics rely on Render service logs, Micrometer counters (`mail.*`, `audio.processing.heartbeats.received`), and the admin health monitor; alert rule definitions are maintained in `infra/observability/`.

---

## 🧰 Tech Stack

| Layer | Technologies |
|---|---|
| **Backend** | Java 21, Spring Boot 4.1.2 (Web, Security, Data JPA, JDBC, Kafka, Actuator), Bun 1.3, TypeScript, Express 5 |
| **Streaming & Events** | Apache Kafka (Aiven), Confluent Schema Registry, Apache Avro, Spring Kafka, Transactional Outbox |
| **Media & Workflows** | FFmpeg / FFprobe 7.1, Shaka Packager 3.9.3, HLS / DASH, Hardware Encoders (`VideoToolbox`, `NVENC`, `QSV`, `AMF`, `VA-API`), Inngest |
| **Data & Search** | PostgreSQL (Aiven), Flyway (`V1`–`V25`), Redis (Upstash, cache-only), Neon Object Storage, ImageKit CDN, Algolia, Recombee |
| **Email** | Resend HTTP API (verified custom domain), SMTP, AWS SES adapters |
| **Web & Admin** | Next.js 16.2, React 19, Tailwind CSS 4, TanStack Query & Table, Redux Toolkit, React Hook Form, Zod, `hls.js`, `shaka-player` |
| **Mobile** | React Native 0.88, Expo SDK 58, Expo Router, `expo-audio`, `expo-video`, AsyncStorage |
| **Infrastructure & CI** | Render, Vercel, Neon Object Storage, Infisical, Terraform, Docker, GitHub Actions |
| **Testing & Tooling** | JUnit 5, Testcontainers (PostgreSQL, Redpanda), Bun Test, Jest, Playwright, Biome |

---

## 🧪 Verification & Test Coverage

| Module | Automated Coverage |
|---|---|
| **Core API (`coreEngine/`)** | 71 test suites (including 30 integration tests): security chains, service unit tests, Redis serialization, ranking engine, admin catalog/jobs/webhooks/analytics against Testcontainers PostgreSQL, and Kafka outbox/consumer flows against Redpanda |
| **Event Contracts (`communication/`)** | Avro `BACKWARD` compatibility verification against committed snapshots, outbox payload serialization, and UUID v7 generation |
| **Media Pipeline (`audioProcessing/`)** | 8 Bun test suites: FFmpeg/Shaka transcoding, media validation, hardware-encoder detection, heuristic audio feature extraction, shorts processing, lyrics parsing, API key auth, and concurrency limiting |
| **Mobile App (`audioApp/`)** | 8 Jest test suites covering Redux queue actions/slices, gapless playback math, crash reporting, and the offline telemetry queue |
| **Web & Admin (`audioFrontend/`, `adminFrontend/`)** | TypeScript type checks + Next.js production builds in CI; Playwright E2E smoke suite with mocked API fixtures in `adminFrontend` |

---

## 🚀 Local Setup

**Prerequisites:** Java 21, Bun 1.3+, Node 20+, Docker (for local Inngest dev server), FFmpeg, Shaka Packager (`packager`), and Infisical CLI access to dev cloud services (Aiven PostgreSQL & Kafka, Upstash Redis, Neon Object Storage).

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
coreEngine/          Core + Admin Spring Boot API, Kafka consumers, outbox relay
communication/       Shared Apache Avro event schemas and topic registry
audioProcessing/     Bun + Express + Inngest + FFmpeg/Shaka media pipeline
audioFrontend/       Next.js 16 listener web player
adminFrontend/       Next.js 16 admin operations dashboard
audioApp/            Expo SDK 58 / React Native mobile client
migration/           Flyway PostgreSQL schema migrations (V1-V27)
infra/               Terraform (hosting, neon), Kafka topic registry, secrets & alert docs
assets/docs/architecture/  AST-based interactive architecture map generator
assets/diagrams/           Rendered SVG architecture diagrams used in documentation
assets/design/             HTML/PNG design references across web, mobile, and admin UIs
```

### Deeper Documentation

| Topic | Document |
|---|---|
| Event pipeline, topics, outbox, and Kafka runbook | [`infra/kafka/README.md`](infra/kafka/README.md) |
| Infisical secrets layout, machine identities, and rotation | [`infra/SECRETS.md`](infra/SECRETS.md) |
| Terraform environments (`hosting`, `neon`) and limits | [`infra/README.md`](infra/README.md) |
| Alert definitions and metrics guide | [`infra/observability/README.md`](infra/observability/README.md) |
| Interactive code-level architecture map generator | [`assets/docs/architecture/README.md`](assets/docs/architecture/README.md) |

---

## 📚 Key Engineering Outcomes & Design Principles

- **Failure-First Event Design:** Designing around duplicate deliveries, interrupted transcodes, and broker outages—using transactional outbox rows, UUID v7 idempotency keys, `ON CONFLICT DO NOTHING` inserts, and Inngest checkpoints—ensures safe retries and consistent analytics.
- **Cost-Aware Architecture:** Auditing background timers across serverless Redis and PostgreSQL eliminated idle polling overhead, cutting Redis traffic by ~90% and keeping database compute idle-friendly.
- **Schema & Deployment Safety:** Enforcing Avro `BACKWARD` compatibility tests, Hibernate `validate` mode, path-filtered CI checks, and `checksPass`-gated Render deployments prevents breaking contracts or unstable builds from reaching production.
- **Infrastructure-Backed Testing:** Testcontainers (`PostgreSQL`, `Redpanda`) and real `ffmpeg`/`packager` binaries catch cold-start producer blocking, serialization mismatches, and transcoding regressions missed by unit mocks.

## 🗺 Roadmap

- [x] Consolidate async side effects onto 3 Aiven Kafka topics with in-process consumers
- [x] Migrate hosting and storage to Terraform-managed Render, Vercel, Neon Object Storage, and Infisical
- [x] Enable verified custom-domain transactional email delivery via Resend
- [ ] Re-enable OpenTelemetry distributed tracing and wire Uptrace notification channels
- [ ] Automate Flyway schema migrations inside a gated staging deployment step
- [ ] Surface per-second skip heatmaps and daily quality charts in the admin dashboard
- [ ] Add encrypted offline audio downloads in the mobile client

---

<div align="center">

**Karan Kumar** · B.Tech Electronics & Communication Engineering, NIT Silchar

[GitHub](https://github.com/karankumar786786) · [LinkedIn](https://www.linkedin.com/in/karan-saw-75a3b8391/)

</div>
