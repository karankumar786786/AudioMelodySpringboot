#!/usr/bin/env bash
# coreEngine ko PROD secrets ke saath is machine pe chalao.
# Secrets Infisical (prod /core) se aate hain - pehle ek baar `infisical login` (infra/SECRETS.md).
# Extra arguments aage pass ho jaate hain.
set -euo pipefail
cd "$(dirname "$0")"

# Ye laptop se asli PROD database/Kafka/S3 se judta hai - galti se na chale isliye confirm.
if [[ "${CONFIRM_PROD:-}" != "prod" ]]; then
  read -r -p "This uses PRODUCTION secrets and data. Type 'prod' to continue: " answer
  [[ "$answer" == "prod" ]] || { echo "Cancelled."; exit 1; }
fi

cd .. && exec infisical run --env=prod --path=/core -- ./mvnw -pl coreEngine spring-boot:run "$@"
