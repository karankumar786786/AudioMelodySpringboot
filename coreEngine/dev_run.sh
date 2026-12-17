#!/usr/bin/env bash
# coreEngine ko local dev secrets ke saath chalao.
# Secrets Infisical (dev /core) se aate hain - pehle ek baar `infisical login` (infra/SECRETS.md).
# Extra arguments aage pass ho jaate hain.
set -euo pipefail
cd "$(dirname "$0")"

cd .. && exec infisical run --env=dev --path=/core -- ./mvnw -pl coreEngine spring-boot:run "$@"
