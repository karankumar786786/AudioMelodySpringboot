#!/usr/bin/env bash
# audioFrontend ko local dev secrets ke saath chalao.
# Secrets Infisical (dev /web) se aate hain - pehle ek baar `infisical login` (infra/SECRETS.md).
# Extra arguments aage pass ho jaate hain.
set -euo pipefail
cd "$(dirname "$0")"

exec infisical run --env=dev --path=/web -- bunx next dev "$@"
