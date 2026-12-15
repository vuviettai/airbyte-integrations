#!/usr/bin/env bash
# Local end-to-end run of destination-outbound-api: the real connector (installDist) writes the sample streams to the
# mock-api project (WireMock, default :18089) and keeps its ledger in a throwaway Postgres.
#   MOCK=http://localhost:18089 PGHOST=localhost PGPORT=15499 ./run.sh [spec|check|write]
set -euo pipefail
cd "$(dirname "$0")"
MOCK=${MOCK:-http://localhost:18089} PGHOST=${PGHOST:-localhost} PGPORT=${PGPORT:-15499}
BIN=${BIN:-../../build/install/destination-outbound-api/bin/destination-outbound-api}
WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT
sed -e "s#\${MOCK}#$MOCK#g" -e "s#\${PGHOST}#$PGHOST#g" -e "s#\${PGPORT}#$PGPORT#g" config.json > "$WORK/config.json"
case "${1:-write}" in
  spec)  "$BIN" --spec ;;
  check) "$BIN" --check --config "$WORK/config.json" ;;
  write) "$BIN" --write --config "$WORK/config.json" --catalog catalog.json < messages.jsonl ;;
esac
