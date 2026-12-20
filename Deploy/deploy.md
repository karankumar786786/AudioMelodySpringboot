# One Melody — EC2 Deployment Guide

Deploy `core` (`karankumar9955/core:latest`), `audioprocessing` (`karankumar9955/audioprocessing:latest`), and `caddy` (`caddy:2-alpine` with automatic HTTPS) on a single EC2 instance.

---

## 1. EC2 Instance & Security Group

- **OS:** Ubuntu 22.04 / 24.04 LTS (recommended: at least `t3.small` / `t3.medium` with 2–4 GB RAM so Spring Boot + FFmpeg run smoothly).
- **Elastic IP:** Attach an Elastic IP so your DNS records don't break on reboot.
- **Inbound Security Group Rules:**
  - `22` (SSH) — your IP
  - `80` (HTTP) — `0.0.0.0/0` (needed for Let's Encrypt)
  - `443` (HTTPS, TCP + UDP) — `0.0.0.0/0`

*(Ports `9090` and `5010` stay private inside Docker; do not expose them publicly.)*

---

## 2. Point DNS Records to Your EC2 Elastic IP

Create `A` records pointing to `<EC2_ELASTIC_IP>`:

| Type | Name | Value |
|---|---|---|
| `A` | `api-one-melody.one-org.me` | `<EC2_ELASTIC_IP>` |
| `A` | `api-admin-one-melody.one-org.me` | `<EC2_ELASTIC_IP>` |
| `A` | `processing-one-melody.one-org.me` | `<EC2_ELASTIC_IP>` |

*(If using Cloudflare, set proxy to **DNS only** while Caddy issues the initial Let's Encrypt certificate, or configure Full (strict) SSL.)*

---

## 3. Install Docker & Docker Compose on EC2

SSH into your EC2 instance and run:

```bash
sudo apt-get update
sudo apt-get install -y ca-certificates curl
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker "$USER"
newgrp docker

docker --version
docker compose version
```

---

## 4. Copy the `Deploy/` Folder to EC2

From your **local machine** (repo root):

```bash
scp -i /path/to/your-key.pem -r Deploy ubuntu@<EC2_ELASTIC_IP>:~/
```

Verify the files arrived on EC2:

```bash
ls -la ~/Deploy
# Expected: Caddyfile, docker-compose.yml, .env, .env.example, ca.pem, deploy.md
chmod 600 ~/Deploy/.env
chmod 644 ~/Deploy/ca.pem
```

> If `~/Deploy/.env` or `~/Deploy/ca.pem` is missing, create `.env` from `.env.example` with your Infisical Universal Auth credentials and place your Aiven Kafka CA cert at `~/Deploy/ca.pem`.

---

## 5. Start the Stack

On EC2:

```bash
cd ~/Deploy
docker compose pull
docker compose up -d
```

Check container status and logs:

```bash
docker compose ps
docker compose logs -f caddy
docker compose logs -f core
docker compose logs -f audioprocessing
```

---

## 6. Verify Health & HTTPS

Wait ~45–60 seconds for Spring Boot (`core`) to finish booting, then run:

```bash
curl -i https://api-one-melody.one-org.me/actuator/health
curl -i https://processing-one-melody.one-org.me/health
```

Both should return `HTTP/2 200` with valid TLS certificates from Let's Encrypt.

---

## 7. Cut Over & Delete Render Services

Once both health checks pass and the web/admin/mobile apps work cleanly against EC2:

1. Update `AUDIO_PROCESSING_URL` in Infisical (`prod /core`) from `https://one-melody-processing.onrender.com` to `https://processing-one-melody.one-org.me` (if you want core calling processing via the public domain).
2. Restart `core` so it picks up the updated Infisical value:
   ```bash
   cd ~/Deploy && docker compose restart core
   ```
3. Delete `one-melody-core` and `one-melody-processing` from the **Render Dashboard**.

---

## 8. Updating to a New Release

After GitHub Actions pushes a new `:latest` image to Docker Hub:

```bash
cd ~/Deploy
docker compose pull
docker compose up -d
docker image prune -f
```
