#!/usr/bin/env bash
#
# Copies custom connectors from this repo into an Airbyte source checkout, where the
# Gradle build (airbyte-cdk bulk toolkit + docker convention plugins) lives, and
# optionally runs the connector's build/deploy scripts there.
#
# This repo is the source of truth. The Airbyte checkout is only a build workspace:
# files there are overwritten (rsync --delete, except build/ and local *.bak-* files).
#
# Usage:
#   tools/sync-to-airbyte.sh [--build] [--deploy <ssh-host>] [connector ...]
#
#   connector   one or more of connectors/* (default: all)
#   --build     run scripts/build-image.sh in the Airbyte checkout after syncing
#   --deploy H  run scripts/deploy-image.sh <version> H after building
#
# Env:
#   AIRBYTE_REPO  path to the Airbyte checkout (default: ../airbyte next to this repo)
#
# Example:
#   tools/sync-to-airbyte.sh destination-mysql
#   tools/sync-to-airbyte.sh --build --deploy cmcdatagw destination-outbound-api

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
AIRBYTE_REPO="${AIRBYTE_REPO:-$ROOT/../airbyte}"
BUILD=0
DEPLOY_HOST=""
CONNECTORS=()

while [ $# -gt 0 ]; do
  case "$1" in
    --build) BUILD=1; shift ;;
    --deploy) DEPLOY_HOST="${2:?--deploy needs an ssh host}"; BUILD=1; shift 2 ;;
    -h|--help) sed -n '2,24p' "$0"; exit 0 ;;
    *) CONNECTORS+=("$1"); shift ;;
  esac
done

if [ ! -x "$AIRBYTE_REPO/gradlew" ]; then
  echo "Airbyte checkout not found at $AIRBYTE_REPO (no gradlew). Set AIRBYTE_REPO." >&2
  exit 1
fi
AIRBYTE_REPO="$(cd "$AIRBYTE_REPO" && pwd)"

if [ ${#CONNECTORS[@]} -eq 0 ]; then
  for d in "$ROOT"/connectors/*/; do CONNECTORS+=("$(basename "$d")"); done
fi

for c in "${CONNECTORS[@]}"; do
  src="$ROOT/connectors/$c"
  dst="$AIRBYTE_REPO/airbyte-integrations/connectors/$c"
  [ -d "$src" ] || { echo "Unknown connector: $c" >&2; exit 1; }
  echo "==> Sync $c -> $dst"
  mkdir -p "$dst"
  rsync -a --delete \
    --exclude build/ --exclude .gradle/ --exclude '*.bak-*' --exclude '.legacy-bak-*' --exclude .DS_Store \
    "$src/" "$dst/"

  if [ "$BUILD" = 1 ]; then
    version="$(grep -m1 'dockerImageTag:' "$dst/metadata.yaml" | awk '{print $2}')"
    echo "==> Build $c:$version"
    "$dst/scripts/build-image.sh" "$version"
    if [ -n "$DEPLOY_HOST" ]; then
      echo "==> Deploy $c:$version to $DEPLOY_HOST"
      "$dst/scripts/deploy-image.sh" "$version" "$DEPLOY_HOST"
    fi
  fi
done
