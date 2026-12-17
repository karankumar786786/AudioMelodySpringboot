#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# One Melody - Core Engine Deployment Script (EC2 Instance 1: Core + Caddy)
#
# Usage:
#   ./deploy.sh [CORE_ELASTIC_IP] [KEY_PATH]
#   If CORE_ELASTIC_IP is omitted, it auto-detects from Terraform production outputs.
# ==============================================================================

GREEN='\033[0;32m'
BLUE='\033[0;34m'
YELLOW='\033[1;33m'
RED='\033[0;31m'
NC='\033[0m'

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/../.." && pwd)"
TF_DIR="${REPO_ROOT}/infra/environments/production"
DEFAULT_KEY="${TF_DIR}/audiomelody-ec2-key.pem"

TARGET_IP="${1:-}"
KEY_PATH="${2:-$DEFAULT_KEY}"

# Auto-detect IP from Terraform if not supplied
if [[ -z "$TARGET_IP" ]]; then
  echo -e "${BLUE}==>${NC} Target IP not provided. Querying Terraform production outputs..."
  if command -v terraform >/dev/null 2>&1 && [[ -d "$TF_DIR/.terraform" ]]; then
    DETECTED_IP=$(terraform -chdir="$TF_DIR" output -json elastic_ips 2>/dev/null | grep -Eo '([0-9]{1,3}\.){3}[0-9]{1,3}' | head -n 1 || true)
    if [[ -n "$DETECTED_IP" ]]; then
      TARGET_IP="$DETECTED_IP"
      echo -e "${GREEN}==> Detected Core Elastic IP:${NC} ${TARGET_IP}"
    fi
  fi
fi

if [[ -z "$TARGET_IP" ]]; then
  echo -e "${RED}Error: Core instance IP not found.${NC}"
  echo "Usage: ./deploy.sh <CORE_ELASTIC_IP> [PATH_TO_PEM_KEY]"
  exit 1
fi

if [[ ! -f "$KEY_PATH" ]]; then
  echo -e "${RED}Error: SSH Private key not found at:${NC} ${KEY_PATH}"
  exit 1
fi

chmod 400 "$KEY_PATH"

echo -e "${BLUE}======================================================${NC}"
echo -e "${GREEN}Deploying Core Engine Stack to: ${TARGET_IP}${NC}"
echo -e "${BLUE}Services: Core (Java Spring Boot 9090: app + admin API, mail, Kafka consumers), Caddy TLS${NC}"
echo -e "${BLUE}======================================================${NC}"

# Check SSH Connectivity
echo -e "${BLUE}==>${NC} Verifying SSH connectivity to ubuntu@${TARGET_IP}..."
until ssh -i "$KEY_PATH" -o StrictHostKeyChecking=no -o ConnectTimeout=5 "ubuntu@${TARGET_IP}" "echo 'SSH connected'" 2>/dev/null; do
  echo -e "${YELLOW}Waiting for SSH... retrying in 5 seconds${NC}"
  sleep 5
done

# Ensure Docker is installed on remote host
echo -e "${BLUE}==>${NC} Checking Docker installation on remote host..."
if ! ssh -i "$KEY_PATH" -o StrictHostKeyChecking=no "ubuntu@${TARGET_IP}" "docker --version" 2>/dev/null; then
  echo -e "${YELLOW}Docker not found on remote instance. Running install_docker.sh...${NC}"
  "${SCRIPT_DIR}/../install_docker.sh" "$TARGET_IP" "$KEY_PATH"
fi

# Prepare remote directory
echo -e "${BLUE}==>${NC} Preparing remote deploy directory (~/app)..."
ssh -i "$KEY_PATH" -o StrictHostKeyChecking=no "ubuntu@${TARGET_IP}" "mkdir -p ~/app"

# Copy deployment bundle. No secret env files: secrets live in Infisical and the containers
# fetch them at start-up (infra/SECRETS.md). ~/app/.env holds only the Infisical machine identity.
echo -e "${BLUE}==>${NC} Transferring docker-compose, Caddyfile and OTel collector config..."
scp -i "$KEY_PATH" -o StrictHostKeyChecking=no \
  "${SCRIPT_DIR}/docker-compose.yml" \
  "${SCRIPT_DIR}/Caddyfile" \
  "${SCRIPT_DIR}/otel-collector-config.yaml" \
  "ubuntu@${TARGET_IP}:~/app/"

# Aiven Kafka ka CA certificate (gitignored; Aiven console -> Kafka service -> "CA certificate").
# Container ise /app/certs/ca.pem pe padhta hai (KAFKA_SSL_TRUSTSTORE_LOCATION).
if [[ ! -f "${SCRIPT_DIR}/certs/ca.pem" ]]; then
  echo -e "${RED}Error: ${SCRIPT_DIR}/certs/ca.pem is missing (download the Aiven Kafka CA certificate).${NC}"
  exit 1
fi
ssh -i "$KEY_PATH" -o StrictHostKeyChecking=no "ubuntu@${TARGET_IP}" "mkdir -p ~/app/certs"
scp -i "$KEY_PATH" -o StrictHostKeyChecking=no "${SCRIPT_DIR}/certs/ca.pem" "ubuntu@${TARGET_IP}:~/app/certs/"

# Old deploys left env files with secrets in ~/app. They are no longer read; say so
# instead of deleting them, so removal stays a deliberate step (see infra/SECRETS.md).
LEFTOVER_ENV=$(ssh -i "$KEY_PATH" -o StrictHostKeyChecking=no "ubuntu@${TARGET_IP}" 'ls ~/app/*.env 2>/dev/null || true')
if ! ssh -i "$KEY_PATH" -o StrictHostKeyChecking=no "ubuntu@${TARGET_IP}" 'grep -q "^INFISICAL_UNIVERSAL_AUTH_CLIENT_SECRET=" ~/app/.env 2>/dev/null'; then
  echo -e "${RED}Error: ~/app/.env on the server needs the Infisical machine identity (INFISICAL_UNIVERSAL_AUTH_CLIENT_ID/_SECRET); see infra/SECRETS.md.${NC}"
  exit 1
fi
if [[ -n "$LEFTOVER_ENV" ]]; then
  echo -e "${YELLOW}Warning: old env files are still on the server and should be removed once the stack is healthy:${NC}"
  echo "$LEFTOVER_ENV"
fi

# Deploy via Docker Compose
echo -e "${BLUE}==>${NC} Pulling latest images and starting services..."
ssh -i "$KEY_PATH" -o StrictHostKeyChecking=no "ubuntu@${TARGET_IP}" 'bash -s' << 'REMOTE_COMMANDS'
set -euo pipefail
cd ~/app
echo "Pulling latest docker images..."
docker compose pull
echo "Starting containers..."
docker compose up -d --remove-orphans
echo "Verifying running containers:"
docker compose ps
REMOTE_COMMANDS

echo -e "${GREEN}======================================================${NC}"
echo -e "${GREEN}Core Engine Stack successfully deployed on ${TARGET_IP}!${NC}"
echo -e "${BLUE}Endpoints configured in Caddyfile:${NC}"
echo -e "  - https://api-one-melody.one-org.me (reverse proxy -> core:9090)"
echo -e "  - https://api.one-org.me (alias -> core:9090)"
echo -e "${BLUE}DNS Setup:${NC} Ensure an 'A' record for api-one-melody.one-org.me points to: ${TARGET_IP}"
echo -e "${GREEN}======================================================${NC}"
