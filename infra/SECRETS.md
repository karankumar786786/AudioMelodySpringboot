# Secrets (Infisical)

All secrets live in one **Infisical** project, **One Melody** (`one-melody`), on Infisical Cloud
**EU** (`eu.infisical.com`). There are no secret `.env` files and no AWS Secrets Manager: every
service gets its secrets from `infisical run` when it starts. The repo root `.infisical.json` holds
the project ID and domain (not secrets).

## Environments and folders

| Folder | Used by | `dev` (local) | `prod` |
|---|---|---|---|
| `/core` | coreEngine and `migration/` | `INNGEST_EVENT_URL` = local Inngest dev server | `INNGEST_EVENT_KEY` (Inngest cloud) |
| `/processing` | audioProcessing | `INNGEST_DEV=1` (local dev server, no keys) | `INNGEST_DEV=0`, `INNGEST_EVENT_KEY`, `INNGEST_SIGNING_KEY` |
| `/web` | audioFrontend | | |
| `/admin` | adminFrontend | | |
| `/mobile` | audioApp (Expo) | | |

### What each folder holds

Only keys a service actually reads belong here. If you remove the code that reads a key, delete
the key from both `dev` and `prod`. Each service's `.env.example` lists the same names with
placeholder values.

| Folder | Keys |
|---|---|
| `/core` | `APPLICATION_NAME`, `APPLICATION_API_KEY`, `PORT`, `DB_URL`, `DB_USER`, `DB_PASSWORD`, `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD`, `REDIS_SSL_ENABLED`, `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `AWS_REGION`, `S3_TEMP_BUCKET`, `S3_PRODUCTION_BUCKET`, `S3_LAKE_BUCKET`, optional: `AWS_ENDPOINT_URL_S3`, `ALGOLIA_APP_ID`, `ALGOLIA_API_KEY`, `ALGOLIA_SEARCH_API_KEY`, `ALGOLIA_INDEX_NAME`, `RECOMBEE_DATABASE_ID`, `RECOMBEE_DATABASE_SECRET`, `RECOMBEE_DATABASE_REGION`, `MAIL_PROVIDER` (prod: `resend`), `MAIL_FROM`, `RESEND_API_KEY` (prod), `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASS`, `SMTP_FROM`, `JWT_SECRET`, `KAFKA_*`, `SCHEMA_REGISTRY_*`, `LAKE_ARCHIVER_ENABLED` (dev: off), `IMAGEKIT_PRIVATE_KEY`, `INNGEST_EVENT_URL` (dev) / `INNGEST_EVENT_KEY` (prod), `AUDIO_PROCESSING_URL`, `AUDIO_PROCESSING_API_KEY`, prod only: `COOKIE_*`, `CORS_ALLOWED_ORIGINS` |
| `/processing` | `APPLICATION_URL`, `APPLICATION_DELETE_URL`, `APPLICATION_API_KEY`, `AUDIO_PROCESSING_API_KEY`, `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `AWS_REGION`, `TEMP_BUCKET_NAME`, `PRODUCTION_BUCKET_NAME`, optional: `AWS_ENDPOINT_URL_S3`, `BASE_PATH`, `VIDEO_BASE_PATH`, `ALGOLIA_APP_ID`, `ALGOLIA_API_KEY`, `ALGOLIA_INDEX_NAME`, `IMAGEKIT_PRIVATE_KEY`, `INNGEST_DEV`, `INNGEST_EVENT_KEY`, `INNGEST_SIGNING_KEY` (prod), `CONCURRENT_TRANSCODING_LIMIT` / `MAX_CONCURRENT_JOBS` |
| `/web` | `NEXT_PUBLIC_API_URL`, `NEXT_PUBLIC_S3_BASE_URL`, `NEXT_PUBLIC_ALGOLIA_APP_ID`, `NEXT_PUBLIC_ALGOLIA_SEARCH_KEY`, `NEXT_PUBLIC_ALGOLIA_INDEX_NAME` |
| `/admin` | `NEXT_PUBLIC_API_URL`, `NEXT_PUBLIC_S3_BASE_URL`, `NEXT_PUBLIC_IMAGEKIT_PUBLIC_KEY` |
| `/mobile` | `EXPO_PUBLIC_API_URL`, `EXPO_PUBLIC_S3_BASE_URL`, `EXPO_PUBLIC_ALGOLIA_APP_ID`, `EXPO_PUBLIC_ALGOLIA_SEARCH_KEY`, `EXPO_PUBLIC_ALGOLIA_INDEX_NAME` |

Redis holds two kinds of data, both with TTLs: the read-through cache (`v4:` keys) and short-lived
state (`state:` keys: OTPs, user and admin sessions, the JWT blacklist, rotated refresh tokens and
playback progress). Postgres holds durable records only.

The Vercel env vars for the websites come from `prod/web` and `prod/admin` through Terraform
(`infra/environments/hosting`): change the value in Infisical, then run `terraform apply` there.
The EAS mobile builds still use their own env settings; copy from `prod/mobile` when you change them.

`prod/terraform` holds the keys Terraform runs with: `RENDER_API_KEY`,
`RENDER_OWNER_ID`, `VERCEL_API_TOKEN`, and the machine identity as `TF_VAR_infisical_client_id` /
`TF_VAR_infisical_client_secret`.

## Local development

```bash
brew install infisical/get-cli/infisical
infisical login --domain=https://eu.infisical.com
```

Every service folder has two scripts. Extra arguments are passed through.

| Service | Dev (`dev` secrets) | Prod (`prod` secrets) |
|---|---|---|
| coreEngine | `./coreEngine/dev_run.sh` | `./coreEngine/production_run.sh` |
| migration | `./migration/dev_run.sh` | `./migration/production_run.sh` |
| audioProcessing | `./audioProcessing/dev_run.sh` | `./audioProcessing/production_run.sh` |
| web player | `./audioFrontend/dev_run.sh` | `./audioFrontend/production_run.sh` |
| admin (:3001) | `./adminFrontend/dev_run.sh` | `./adminFrontend/production_run.sh` |
| mobile | `./audioApp/dev_run.sh` | `./audioApp/production_run.sh` |

`bun run dev` (and `bun run start` in audioApp) call `dev_run.sh`, so both work.
`production_run.sh` runs on your machine against the **real prod database, Kafka and AWS S3 storage**, so it
asks you to type `prod` first (or set `CONFIRM_PROD=prod`). It is not used by the prod containers:
they start through `entrypoint.sh` (below).

`--env` defaults to `dev`. To change a value, edit it in the Infisical UI (or
`infisical secrets set KEY=value --env=dev --path=/core`) and restart the service. Infisical keeps
every version of a secret, so a bad change can be rolled back.

## Production containers

`coreEngine/entrypoint.sh` and `audioProcessing/entrypoint.sh` log in to Infisical with a machine
identity (Universal Auth) and start the app through `infisical run --env=prod --path=<folder>`.
If the login fails the container stops instead of starting with defaults.

One-time, before deploying:

1. In Infisical: *Access control -> Identities -> Create* (org role **No access**), add
   **Universal Auth**, create a client secret. In the One Melody project, add the identity with a
   role that can only **read** secrets in `prod`.
2. Store its client ID and secret in `prod` `/terraform` as `TF_VAR_infisical_client_id` and
   `TF_VAR_infisical_client_secret`. Terraform (`infra/environments/hosting`) passes them to the
   Render services as `INFISICAL_UNIVERSAL_AUTH_CLIENT_ID` / `_SECRET`.

The identity in use is `one-melody-prod`. Infisical's free plan has no custom roles, so it has the
built-in **Viewer** role (read-only, but it can read `dev` too).

The Kafka CA certificate is not a secret but the container still needs it as a file: it is in
`prod` `/terraform` as `TF_VAR_kafka_ca_pem_b64` (base64 PEM), and Render mounts it at
`/etc/secrets/ca.pem` on the core service.

## Kafka: dev and prod share one cluster

`dev/core` and `prod/core` point at the same Aiven Kafka cluster and Schema Registry, with the same
consumer groups (`melody-archive`, `melody-mail`). `LAKE_ARCHIVER_ENABLED` is off in dev for this reason. If a prod server and a laptop run at the same
time, Kafka splits the messages between them, so some activity or emails get handled by the wrong
environment. Before going live, give prod its own cluster or different group IDs.

The Kafka truststore keys are not in `prod/core` on purpose: Terraform sets
`KAFKA_SSL_TRUSTSTORE_TYPE` and `KAFKA_SSL_TRUSTSTORE_LOCATION` on the Render service
(`infra/environments/hosting/render.tf`) to the mounted `/etc/secrets/ca.pem`.

## Rotate these

The Aiven Postgres, Kafka (`avnadmin`) and Valkey passwords were shared in a chat session. Rotate them in Aiven,
then update `/core` (and `/processing` for Valkey) in the environment that uses them.
