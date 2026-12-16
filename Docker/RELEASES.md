# Releasing to production

Production no longer deploys on every push to `main`.

| Tag | Who moves it | Used by |
|---|---|---|
| `:sha-<7 chars>` | CI, on every push to `main` that changes the service | Nothing directly. One per build, kept for rollbacks. |
| `:latest` | CI, on every push to `main` that changes the service | Nothing directly. The newest tested build. |
| `:stable` | You, with the **Promote to Production** workflow | The production compose files. Watchtower deploys it. |
| `:stable-previous` | The promote workflow, before it moves `:stable` | One-step rollback. |

Images: `core` (core server) and `audioprocessing` (processing server). The old `admin`, `mail` and
`streams` images are retired; their code now runs inside `core`.

## Ship a change

1. Merge to `main`. CI tests the changed services and pushes `:latest` and `:sha-<sha>`.
2. In GitHub, open **Actions → Promote to Production → Run workflow**.
   - **services**: `all`, or one service.
   - **sha**: the 7-character commit SHA to ship. Leave it empty to ship the current `:latest`.
3. Watchtower on each server notices the new `:stable` within about 30 seconds and restarts that container.
   The workflow then checks the public health endpoints and fails if one doesn't recover.

A SHA only exists for services that changed in that commit. Promoting `all` with a SHA moves only those services; the others keep their current `:stable`.

## Roll back

Run **Promote to Production** again with the SHA of the last good build, for the affected service.
`git log --oneline -- <service folder>` lists candidate SHAs.

## One-time cutover (do these in order)

The compose files now say `:stable`, but no `:stable` tag exists on Docker Hub yet.
If the servers get the new compose files before that tag exists, the containers can't be pulled.

1. Merge this change to `main`.
2. Run **Promote to Production** with `services: all` and an empty `sha`.
   This copies today's `:latest` to `:stable` without changing what is running.
3. Copy the new compose files to both servers and restart them on `:stable`:
   ```bash
   ./Docker/core/deploy.sh
   ./Docker/admin/deploy.sh
   ```
   `deploy.sh` also copies each server's env files from this folder, so check they match the server's copies first.
4. From then on, pushes to `main` no longer change production until you promote.

## Moving production to the simplified stack (`main-simple`)

`main-simple` folds the Django admin API, the streams service and the mail worker into `core`,
moves Postgres and Kafka to Aiven, and makes Redis cache-only. Production still runs the old
stack from `main`. When you decide to switch, do this in order:

1. **Freeze writes.** Pause admin uploads and accept a few minutes of downtime.
2. **Re-copy the data** from Neon to Aiven (the same `pg_dump | psql` copy used for dev), then run
   the migrations against Aiven: `cd migration && ../mvnw spring-boot:run` (brings it to V23).
3. **Secrets:** put the Aiven values in `onemelody/prod/db` and `onemelody/prod/kafka` (see
   `infra/SECRETS.md`; the Kafka secret also needs `SCHEMA_REGISTRY_AUTH_SOURCE=USER_INFO` and
   `SCHEMA_REGISTRY_USER_INFO`), add `INNGEST_EVENT_KEY` to `onemelody/prod/core`, and download the
   Aiven Kafka CA certificate to `Docker/core/certs/ca.pem`.
4. **Merge `main-simple` into `main`**, let CI build `core` and `audioprocessing`, then promote both.
5. **Deploy both servers** (`./Docker/core/deploy.sh`, `./Docker/admin/deploy.sh`). `--remove-orphans`
   stops the old `mail`, `admin`, `redpanda`, `streams` and `lake-writer` containers.
6. **Admin website:** set `NEXT_PUBLIC_API_URL=https://api-one-melody.one-org.me` in Vercel and
   redeploy. The old `api-admin-one-melody` DNS record can then be removed.
7. **Check:** admin login (OTP email arrives), upload one short song end to end (job reaches
   COMPLETED, song plays, appears in search), play a song in the app (history and analytics move).
8. **Turn off local consumers:** dev now shares production's Kafka, so set
   `KAFKA_CONSUMERS_ENABLED=false` and `OUTBOX_RELAY_ENABLED=false` in your local `coreEngine/.env`.
9. **Afterwards, deliberately:**
   - rotate the Aiven Postgres and Kafka passwords (they were shared in chat during setup);
   - delete the retired secrets (`onemelody/prod/admin`, `onemelody/prod/streams`) and old env files on the servers;
   - in Terraform, remove the Kafka EBS volume and the lake bucket only once you no longer need their data
     (`terraform apply` would delete them);
   - stop Neon once you are sure you won't roll back.

**Rollback:** promote the previous `:stable` tags for `core` and `audioprocessing`, redeploy the
servers from `main`'s old compose files, and point the admin website back at `api-admin-one-melody`.
Data written to Aiven after the switch is not in Neon.
