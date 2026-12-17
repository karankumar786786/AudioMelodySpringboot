# AudioMelody Infrastructure (Terraform)

Terraform for where One Melody runs: Render (backends), Vercel (websites) and Neon Object Storage (files).

---

## 📁 Repository Layout

```
infra/
├── environments/
│   ├── hosting/        # Render (coreEngine + audioProcessing) and Vercel (web + admin) deploys
│   └── neon/           # Neon project "one-melody": Object Storage buckets (temp, production, lake) and the S3 key pair
```

The old AWS setup (VPC, two EC2 servers, IAM roles) was removed when the apps moved to Render.

File storage is **Neon Object Storage** (S3-compatible), not AWS S3. The database stays on Aiven
Postgres for both dev and prod; the Postgres that Neon creates with the project is unused.

---

## 🚀 Environments

### 0. `hosting` Environment
Deploys the four apps from the `main-simple` branch:

| App | Where | Built from |
|---|---|---|
| coreEngine (app API + admin API) | Render web service `one-melody-core` | `coreEngine/Dockerfile` |
| audioProcessing | Render web service `one-melody-processing` | `audioProcessing/Dockerfile` |
| web player | Vercel project `audio-melody-springboot` (imported) | `audioFrontend/` |
| admin | Vercel project `audio-melody-springboot-ewzq` (imported) | `adminFrontend/` |

- **Render** services get only the Infisical machine identity (`INFISICAL_*`). `entrypoint.sh`
  fetches everything else from Infisical `prod` when the container starts, so no secrets are
  copied into Render. Pushes to the branch redeploy only the service whose folder changed.
- **Vercel** env vars are read from Infisical `prod` `/web` and `/admin` and written to the
  projects (`NEXT_PUBLIC_*` as plain, the rest as sensitive). Changing them triggers a new
  production deploy, because `NEXT_PUBLIC_*` values are baked in at build time.
- Each Vercel project has an ignore rule (`git diff --quiet HEAD^ HEAD -- .`): Vercel builds a
  commit only if it changed that site's folder. Other commits show as *Canceled*, not failed, so
  backend-only pushes don't use up the free plan's daily build limit.
- The plan defaults to Render **free**: 512 MB RAM, and the service sleeps after 15 minutes
  without HTTP traffic, which also stops the Kafka consumers and the outbox relay until the next
  request wakes it. Set `render_plan = "starter"` (or larger) to keep it always on.
- **Free-plan limits:**
  - A free Render workspace allows only **2 custom domains** in total. Both go to core
    (`api-one-melody` and `api-admin-one-melody`), because the login cookies
    (`COOKIE_DOMAIN=.one-org.me`) need the API on `one-org.me`. Processing uses
    `https://one-melody-processing.onrender.com` (that's `AUDIO_PROCESSING_URL` in `prod/core`
    and the Inngest app URL).
  - The Render provider sends a maintenance-mode setting on every **update**, which Render
    rejects for free services. Creating works; for an in-place change, make it in the Render
    dashboard or API and then run `terraform apply -refresh-only`. On a paid plan normal
    applies work.
- Point a CNAME for each core domain at `one-melody-core.onrender.com`.
- `RENDER_OWNER_ID` is the **workspace** ID (`tea-...`, from `GET /v1/owners`), not the user ID.

One-time setup:
1. Connect GitHub to Render (Render dashboard -> Account -> Git) so it can read the repo.
2. Create the Infisical machine identity (see `infra/SECRETS.md`, "Production containers").
3. Put the keys in Infisical `prod` `/terraform`:
   `RENDER_API_KEY`, `RENDER_OWNER_ID`, `VERCEL_API_TOKEN`,
   `TF_VAR_infisical_client_id`, `TF_VAR_infisical_client_secret`.

```bash
cd infra/environments/hosting
terraform init
infisical run --env=prod --path=/terraform -- terraform plan
infisical run --env=prod --path=/terraform -- terraform apply
```

State is local (`terraform.tfstate`, gitignored); it holds the Vercel env values and the identity secret.

### 1. `neon` Environment
Creates the Neon project `one-melody` in `aws-ap-southeast-1` with:
- `one-melody-temp`: private bucket for raw uploads (presigned PUT from admin and the app).
- `one-melody-production`: `public_read` bucket for processed audio, video and HLS/DASH files.
  The access level can't be changed later; a new bucket is needed to change it.
- `one-melody-lake`: private bucket for the activity data lake (raw listening events from `activity.v1`).
  It holds user listening history, so it must never be public.
- `one-melody-services`: a `storage:read` + `storage:write` credential (the S3 key pair for core and processing).

State is local (`terraform.tfstate`, gitignored, and it holds the S3 secret key). The Neon API key
is in Infisical at `prod` `/terraform` as `NEON_API_KEY`:

```bash
cd infra/environments/neon
terraform init
infisical run --env=prod --path=/terraform -- terraform apply
terraform output -raw secret_access_key   # AWS_SECRET_ACCESS_KEY, goes to Infisical
```

Neon needs path-style S3 requests and an endpoint override, so every client sets
`AWS_ENDPOINT_URL_S3` plus `forcePathStyle` (`coreEngine` `S3Clients`, `audioProcessing/lib/s3`).
Neon stores lifecycle rules but does not run them, so nothing auto-expires the temp bucket (AWS
used to expire it after 7 days). Raw uploads are removed only when a job is cancelled or a song or
short is deleted; successful uploads stay until cleaned up by hand.
