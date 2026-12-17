#!/bin/sh
# Container ka entrypoint: Infisical se secrets env me daalo, phir app chalao.
#
# INFISICAL_UNIVERSAL_AUTH_CLIENT_ID / _CLIENT_SECRET (server ki ~/app/.env se) set hon to
# machine identity se login, phir `infisical run` INFISICAL_PATH folder ke secrets ke saath app chalata hai.
# Ye set na hon to sirf app chalta hai (jaise local docker run, jahan env khud diya ho).
# Login fail ho to container band - localhost defaults ke saath chalne se behtar. Values kabhi print nahi hoti.
set -eu

if [ -n "${INFISICAL_UNIVERSAL_AUTH_CLIENT_ID:-}" ]; then
  : "${INFISICAL_PROJECT_ID:?INFISICAL_PROJECT_ID is required}"
  : "${INFISICAL_PATH:?INFISICAL_PATH is required}"
  if ! INFISICAL_TOKEN="$(infisical login --method=universal-auth --silent --plain)"; then
    echo "entrypoint: Infisical login failed" >&2
    exit 1
  fi
  # client secret app tak na jaaye; token env me (argument me nahi, taaki `ps` me na dikhe)
  unset INFISICAL_UNIVERSAL_AUTH_CLIENT_ID INFISICAL_UNIVERSAL_AUTH_CLIENT_SECRET
  export INFISICAL_TOKEN
  exec infisical run --projectId="$INFISICAL_PROJECT_ID" --env="${INFISICAL_ENV:-prod}" \
    --path="$INFISICAL_PATH" --silent -- "$@"
fi

# exec: shell ki jagah app hi PID 1 ban jaata hai, taaki docker stop ka signal seedha app ko mile
exec "$@"
