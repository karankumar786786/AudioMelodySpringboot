#!/usr/bin/env bash
# Purani .env files ko Infisical ke dev aur prod environments me daalo (ek-baar ka kaam, doobara chalana safe).
# Values kabhi print nahi hoti: CLI ka output /dev/null me jaata hai, sirf key count dikhta hai.
#
#   dev  = local development: Inngest local dev server (INNGEST_DEV=1 / INNGEST_EVENT_URL=localhost)
#   prod = production: Inngest cloud (INNGEST_EVENT_KEY, INNGEST_SIGNING_KEY, INNGEST_DEV=0)
#
# Pehle: infisical login --domain=https://eu.infisical.com   (repo root ka .infisical.json project batata hai)
# Chalao (repo root se): infra/scripts/env-to-infisical.sh
set -euo pipefail

cd "$(dirname "$0")/../.."
tmp_dir="$(mktemp -d)"
trap 'rm -rf "$tmp_dir"' EXIT

# Folder banao (pehle se ho to error ignore)
ensure_folder() {
  infisical secrets-manager folders create "${2#/}" --env="$1" --path=/ --silent >/dev/null 2>&1 || true
}

# upload <env> <folder> <file>
upload() {
  local env_slug="$1" path="$2" file="$3"
  if [[ ! -f "$file" ]]; then
    echo "skip  $file (nahi mili)"
    return
  fi
  ensure_folder "$env_slug" "$path"
  # Infisical khaali value nahi leta; KEY= jaisi lines chhod do (app ke liye unset = khaali)
  local clean="$tmp_dir/clean.env"
  grep -vE '^[A-Za-z_][A-Za-z0-9_]*=(""|'"''"')?[[:space:]]*$' "$file" > "$clean" || true
  infisical secrets set --file="$clean" --env="$env_slug" --path="$path" --silent >/dev/null
  echo "ok    $file -> $env_slug$path ($(grep -cE '^[A-Za-z_][A-Za-z0-9_]*=' "$clean") keys)"
}

# ---- dev: local services (Inngest local dev server) ----
upload dev /core       coreEngine/.env
upload dev /processing audioProcessing/.env
upload dev /web        audioFrontend/.env.local
upload dev /admin      adminFrontend/.env.local
upload dev /mobile     audioApp/.env

# ---- prod: Inngest cloud keys ----
upload prod /core       Docker/core/core.env
upload prod /processing Docker/admin/process.env
upload prod /web        Docker/frontends/audioFrontend.env
upload prod /admin      Docker/frontends/adminFrontend.env

# core bhi Inngest events bhejta hai: prod me cloud event key chahiye (process.env wali), local URL nahi
if [[ -f Docker/admin/process.env ]]; then
  grep -E '^INNGEST_EVENT_KEY=' Docker/admin/process.env > "$tmp_dir/core-inngest.env" || true
  upload prod /core "$tmp_dir/core-inngest.env"
fi
printf 'INNGEST_DEV=0\n' > "$tmp_dir/processing-inngest.env"
upload prod /processing "$tmp_dir/processing-inngest.env"
