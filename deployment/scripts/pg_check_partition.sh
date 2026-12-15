#!/usr/bin/env bash
# Check (and optionally fix) that PostgreSQL data directory lives on /u01.
# Usage:
#   sudo ./pg_check_partition.sh              # report only, no changes
#   sudo ./pg_check_partition.sh --fix         # move data dir to /u01 if needed
#   sudo ./pg_check_partition.sh --fix --target /u01/postgresql  # custom base path

set -euo pipefail

TARGET_BASE="/u01/postgresql"
DO_FIX=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --fix) DO_FIX=1; shift ;;
    --target) TARGET_BASE="$2"; shift 2 ;;
    *) echo "Unknown arg: $1" >&2; exit 1 ;;
  esac
done

if [[ $EUID -ne 0 ]]; then
  echo "Must run as root (sudo)." >&2
  exit 1
fi

if ! command -v psql >/dev/null 2>&1; then
  echo "psql not found in PATH." >&2
  exit 1
fi

PSQL="sudo -u postgres psql -tAqX"

DATA_DIR=$($PSQL -c "SHOW data_directory;" | xargs)
CONFIG_FILE=$($PSQL -c "SHOW config_file;" | xargs)
PG_VERSION=$($PSQL -c "SHOW server_version;" | xargs)

if [[ -z "$DATA_DIR" ]]; then
  echo "Could not determine data_directory. Is PostgreSQL running?" >&2
  exit 1
fi

MOUNT_POINT=$(df --output=target "$DATA_DIR" | tail -1)
DATA_SIZE=$(du -sh "$DATA_DIR" 2>/dev/null | cut -f1)

echo "=== PostgreSQL partition check ==="
echo "server_version : $PG_VERSION"
echo "data_directory : $DATA_DIR"
echo "config_file    : $CONFIG_FILE"
echo "mount_point    : $MOUNT_POINT"
echo "data_size      : $DATA_SIZE"
echo
df -h /root /var /u01 2>/dev/null || true
echo

if [[ "$MOUNT_POINT" == "/u01" || "$MOUNT_POINT" == /u01/* ]]; then
  echo "OK: data_directory is already on /u01."
  exit 0
fi

echo "WARNING: data_directory is on '$MOUNT_POINT', not /u01."

if [[ $DO_FIX -eq 0 ]]; then
  echo
  echo "Re-run with --fix to move it to $TARGET_BASE (requires downtime)."
  exit 2
fi

echo
echo "=== Fixing: moving data to $TARGET_BASE ==="

# Detect service / cluster (Debian-style pg_lsclusters, else fall back to unit name)
SERVICE=""
CLUSTER_VER=""
CLUSTER_NAME=""
if command -v pg_lsclusters >/dev/null 2>&1; then
  read -r CLUSTER_VER CLUSTER_NAME _ <<<"$(pg_lsclusters -h | head -1)"
fi

NEW_DATA_DIR="$TARGET_BASE"
if [[ -n "$CLUSTER_VER" && -n "$CLUSTER_NAME" ]]; then
  NEW_DATA_DIR="$TARGET_BASE/$CLUSTER_VER/$CLUSTER_NAME"
else
  # fall back: mirror last two path components of current DATA_DIR
  NEW_DATA_DIR="$TARGET_BASE/$(basename "$(dirname "$DATA_DIR")")/$(basename "$DATA_DIR")"
fi

echo "New data_directory will be: $NEW_DATA_DIR"

# Free space check
NEEDED_KB=$(du -sk "$DATA_DIR" | cut -f1)
AVAIL_KB=$(df --output=avail "$TARGET_BASE" 2>/dev/null | tail -1 || df --output=avail / | tail -1)
if [[ -z "$AVAIL_KB" ]]; then
  mkdir -p "$TARGET_BASE"
  AVAIL_KB=$(df --output=avail "$TARGET_BASE" | tail -1)
fi
if (( AVAIL_KB < NEEDED_KB + 1024*1024 )); then
  echo "ERROR: not enough free space on target (need ~${NEEDED_KB}KB + headroom, have ${AVAIL_KB}KB)." >&2
  exit 1
fi

read -r -p "This will STOP PostgreSQL and copy ${DATA_SIZE} of data. Continue? [y/N] " CONFIRM
if [[ ! "$CONFIRM" =~ ^[Yy]$ ]]; then
  echo "Aborted."
  exit 1
fi

# Find the systemd unit actually managing this cluster
if [[ -n "$CLUSTER_VER" && -n "$CLUSTER_NAME" ]]; then
  SERVICE="postgresql@${CLUSTER_VER}-${CLUSTER_NAME}"
else
  SERVICE=$(systemctl list-units --type=service --all 2>/dev/null \
    | grep -oE 'postgresql[^ ]*\.service' | head -1 | sed 's/\.service$//')
  SERVICE="${SERVICE:-postgresql}"
fi

echo "Stopping service: $SERVICE"
systemctl stop "$SERVICE"

mkdir -p "$(dirname "$NEW_DATA_DIR")"
echo "Copying data (rsync)..."
rsync -a --info=progress2 "$DATA_DIR"/ "$NEW_DATA_DIR"/
chown -R postgres:postgres "$(dirname "$NEW_DATA_DIR")"
chmod 700 "$NEW_DATA_DIR"

echo "Updating $CONFIG_FILE"
cp "$CONFIG_FILE" "${CONFIG_FILE}.bak.$(date +%Y%m%d%H%M%S)"
if grep -qE '^data_directory' "$CONFIG_FILE"; then
  sed -i "s|^data_directory *=.*|data_directory = '${NEW_DATA_DIR}'|" "$CONFIG_FILE"
else
  echo "data_directory = '${NEW_DATA_DIR}'" >> "$CONFIG_FILE"
fi

echo "Starting service: $SERVICE"
systemctl start "$SERVICE"
sleep 2

NEW_CHECK=$($PSQL -c "SHOW data_directory;" | xargs)
if [[ "$NEW_CHECK" == "$NEW_DATA_DIR" ]]; then
  echo
  echo "SUCCESS: data_directory is now $NEW_CHECK"
  echo "Old data dir left in place at: $DATA_DIR"
  echo "Verify everything works, then remove it manually:"
  echo "  sudo rm -rf '$DATA_DIR'"
else
  echo "ERROR: verification failed. Current data_directory reports: $NEW_CHECK" >&2
  echo "Old data dir is untouched at $DATA_DIR; config backup at ${CONFIG_FILE}.bak.*" >&2
  exit 1
fi
