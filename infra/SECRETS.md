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

The websites on Vercel and the EAS mobile builds still use their own env settings; copy from
`prod/web`, `prod/admin` and `prod/mobile` when you change them (or use Infisical's Vercel integration).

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
`production_run.sh` runs on your machine against the **real prod database, Kafka and Neon storage**, so it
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
2. On each server, put the identity in `~/app/.env` (only you can read it; never in git):
   ```bash
   ssh ubuntu@<server> 'umask 077; cat > ~/app/.env'   # then paste the two lines, Ctrl-D
   ```
   ```
   INFISICAL_UNIVERSAL_AUTH_CLIENT_ID=...
   INFISICAL_UNIVERSAL_AUTH_CLIENT_SECRET=...
   ```
   `deploy.sh` refuses to deploy while it is missing. Docker compose reads it for `${...}`.

## Re-importing from .env files

`infra/scripts/env-to-infisical.sh` uploads the old local `.env` files (dev) and the
`Docker/*/*.env` files (prod). It prints key counts, never values, and is safe to re-run.

## Kafka: dev and prod share one cluster

`dev/core` and `prod/core` point at the same Aiven Kafka cluster and Schema Registry, with the same
consumer groups (`melody-activity`, `melody-mail`). If a prod server and a laptop run at the same
time, Kafka splits the messages between them, so some activity or emails get handled by the wrong
environment. Before going live, give prod its own cluster or different group IDs.

The Kafka truststore keys are not in `prod/core` on purpose: the prod compose file sets
`KAFKA_SSL_TRUSTSTORE_TYPE` and `KAFKA_SSL_TRUSTSTORE_LOCATION` to the path inside the container.

## Rotate these

The Aiven Postgres, Kafka (`avnadmin`) and Valkey passwords were shared in a chat session. Rotate them in Aiven,
then update `/core` (and `/processing` for Valkey) in the environment that uses them.
