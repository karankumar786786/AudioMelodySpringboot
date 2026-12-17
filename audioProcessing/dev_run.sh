#!/usr/bin/env bash
# audioProcessing ko local dev secrets ke saath chalao.
# Secrets Infisical (dev /processing) se aate hain - pehle ek baar `infisical login` (infra/SECRETS.md).
# Extra arguments aage pass ho jaate hain.
set -euo pipefail
cd "$(dirname "$0")"

exec infisical run --env=dev --path=/processing -- bun run index.ts "$@"
