#!/usr/bin/env bash
# audioApp ko local dev secrets ke saath chalao.
# Secrets Infisical (dev /mobile) se aate hain - pehle ek baar `infisical login` (infra/SECRETS.md).
# Extra arguments aage pass ho jaate hain.
set -euo pipefail
cd "$(dirname "$0")"

exec infisical run --env=dev --path=/mobile -- bunx expo start "$@"
