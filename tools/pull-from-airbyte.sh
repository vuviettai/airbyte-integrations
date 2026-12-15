#!/usr/bin/env bash
#
# Reverse of sync-to-airbyte.sh: copies connectors edited directly inside the Airbyte
# checkout back into this repo, so they can be committed here.
#
# Usage:  tools/pull-from-airbyte.sh [connector ...]      (default: all in connectors/)
# Env:    AIRBYTE_REPO (default: ../airbyte)

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
AIRBYTE_REPO="${AIRBYTE_REPO:-$ROOT/../airbyte}"
CONNECTORS=("$@")
if [ ${#CONNECTORS[@]} -eq 0 ]; then
  for d in "$ROOT"/connectors/*/; do CONNECTORS+=("$(basename "$d")"); done
fi

for c in "${CONNECTORS[@]}"; do
  src="$AIRBYTE_REPO/airbyte-integrations/connectors/$c"
  [ -d "$src" ] || { echo "Not in Airbyte checkout: $src" >&2; exit 1; }
  echo "==> Pull $c <- $src"
  rsync -a --delete \
    --exclude build/ --exclude .gradle/ --exclude '*.bak-*' --exclude '.legacy-bak-*' --exclude .DS_Store \
    "$src/" "$ROOT/connectors/$c/"
done
git -C "$ROOT" status --short connectors
