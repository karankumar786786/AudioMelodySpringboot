#!/usr/bin/env bash
# adminFrontend ko local dev secrets ke saath chalao.
# Secrets Infisical (dev /admin) se aate hain - pehle ek baar `infisical login` (infra/SECRETS.md).
# Extra arguments aage pass ho jaate hain.
set -euo pipefail
cd "$(dirname "$0")"

exec infisical run --env=dev --path=/admin -- bunx next dev -p 3001 "$@"
