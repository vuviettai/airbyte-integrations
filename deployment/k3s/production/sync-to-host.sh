#!/usr/bin/env bash
#
# Packages the k3s-on-host Airbyte deployment (install-k3s.sh, Makefile.host,
# values-host.yaml, nginx-*-host.yaml, README.host.md, .env.example,
# pull-images.sh) into a tarball and ships it to a remote host over plain
# SSH (tar -> scp -> tar).
# Uses tar instead of zip/unzip since tar is the one archiver guaranteed to
# be present on both ends.
#
# .env (real Postgres credentials) is NEVER included - fill it in directly
# on the remote after extracting.
#
# Usage:
#   ./sync-to-host.sh
#   REMOTE=other-alias REMOTE_PATH=~/other/path ./sync-to-host.sh

set -euo pipefail

REMOTE="${REMOTE:-live-ioc-th}"
REMOTE_PATH="${REMOTE_PATH:-~/ioc/airbyte}"
ARCHIVE_NAME="airbyte-host-deploy.tar.gz"

FILES=(
  install-k3s.sh
  Makefile.host
  values-host.yaml
  nginx-config-host.yaml
  nginx-deployment-host.yaml
  expose-server-host.yaml
  README.host.md
  .env.example
  pull-images.sh
)

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

for f in "${FILES[@]}"; do
  [ -f "$f" ] || { echo "Missing $f, aborting" >&2; exit 1; }
done

echo "======================================"
echo " Packaging ${#FILES[@]} files -> $ARCHIVE_NAME"
echo "======================================"
rm -f "$ARCHIVE_NAME"
tar -czf "$ARCHIVE_NAME" "${FILES[@]}"

echo "======================================"
echo " Uploading to $REMOTE:$REMOTE_PATH"
echo "======================================"
ssh "$REMOTE" "mkdir -p $REMOTE_PATH"
scp "$ARCHIVE_NAME" "$REMOTE:$REMOTE_PATH/"

echo "======================================"
echo " Extracting on $REMOTE"
echo "======================================"
ssh "$REMOTE" "cd $REMOTE_PATH && tar -xzf $ARCHIVE_NAME && rm -f $ARCHIVE_NAME && chmod +x install-k3s.sh pull-images.sh"

rm -f "$ARCHIVE_NAME"

echo ""
echo "Done. Next, on $REMOTE:"
echo "  cd $REMOTE_PATH"
echo "  cp .env.example .env   # then edit .env with real Postgres values"
echo "  make -f Makefile.host start"
