#!/usr/bin/env bash
# adminFrontend ko PROD secrets ke saath is machine pe chalao.
# Secrets Infisical (prod /admin) se aate hain - pehle ek baar `infisical login` (infra/SECRETS.md).
# Extra arguments aage pass ho jaate hain.
set -euo pipefail
cd "$(dirname "$0")"

# Ye laptop se asli PROD database/Kafka/S3 se judta hai - galti se na chale isliye confirm.
if [[ "${CONFIRM_PROD:-}" != "prod" ]]; then
  read -r -p "This uses PRODUCTION secrets and data. Type 'prod' to continue: " answer
  [[ "$answer" == "prod" ]] || { echo "Cancelled."; exit 1; }
fi

# NEXT_PUBLIC_* build ke time bundle me jaate hain, isliye build bhi prod secrets ke saath
exec infisical run --env=prod --path=/admin -- sh -c 'bunx next build && exec bunx next start -p 3001 "$@"' sh "$@"
