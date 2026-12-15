#!/usr/bin/env bash
#
# setup-new-environment.sh
#
# Run this once on a freshly provisioned Airbyte host, right after
# `abctl local install` has finished and the Kind cluster is up, to
# pre-apply all known TLS-trust workarounds before you try syncing any
# connector. This avoids re-discovering the same SSLError:
# CERTIFICATE_VERIFY_FAILED issue on every new environment.
#
# It simply loops over KNOWN_SSL_TARGETS and calls fix-ssl-trust.sh for
# each host:port that is known to have an incomplete TLS chain.
#
# Usage:
#   ./setup-new-environment.sh
#
# Requirements: run as a user that can run `docker` on the box where abctl
# (and its Kind cluster container) is installed.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

# --- Config -----------------------------------------------------------
# CDK/image tag used by the manifest-only (low-code) connectors on this
# instance. Must match the `version:` field at the top of the connector
# YAML manifests (btxh-nkt.yaml, btxh-csxh.yaml, ...). If you have
# connectors pinned to different CDK versions, add one entry per image tag
# below.
IMAGE="airbyte/source-declarative-manifest:7.23.7"

# Name of the Kind control-plane container abctl creates.
KIND_CONTAINER="airbyte-abctl-control-plane"

# host:port pairs of upstream APIs known to have an incomplete TLS chain
# (missing intermediate CA certificate), requiring the workaround in
# fix-ssl-trust.sh. Add a new line here whenever you hit this error again
# for a different host — no need to touch fix-ssl-trust.sh itself.
KNOWN_SSL_TARGETS=(
  "nguoikhuyettat.moh.gov.vn:10001"   # source: btxh-nkt (NKT stream) - missing GlobalSign GCC R46 OV TLS CA 2025
  # "another-host.gov.vn:443"         # thêm ở đây khi phát hiện lỗi tương tự
)
# ------------------------------------------------------------------------

log()  { echo "==> $*"; }

log "Waiting for abctl Kind cluster container '${KIND_CONTAINER}' to be up..."
tries=0
until docker ps --format '{{.Names}}' | grep -qx "${KIND_CONTAINER}"; do
  tries=$((tries + 1))
  if [ "${tries}" -ge 60 ]; then
    echo "!!  Timed out waiting for ${KIND_CONTAINER}. Is abctl installed/running?" >&2
    exit 1
  fi
  sleep 5
done
log "Kind cluster is up."

if [ "${#KNOWN_SSL_TARGETS[@]}" -eq 0 ]; then
  log "No known SSL targets configured. Nothing to do."
  exit 0
fi

# Make sure the base image is pulled once up front (fix-ssl-trust.sh builds
# FROM it for every target, so pulling it first avoids repeating the pull).
log "Pulling base image ${IMAGE}..."
docker pull "${IMAGE}"

status=0
for target in "${KNOWN_SSL_TARGETS[@]}"; do
  host="${target%%:*}"
  port="${target##*:}"
  echo
  echo "==================================================================="
  echo " Applying TLS trust fix for ${host}:${port}"
  echo "==================================================================="
  if ! "${SCRIPT_DIR}/fix-ssl-trust.sh" "${host}" "${port}" "${IMAGE}" "${KIND_CONTAINER}"; then
    echo "!!  Fix failed for ${host}:${port} — see output above." >&2
    status=1
  fi
done

echo
if [ "${status}" -eq 0 ]; then
  log "All known certificate fixes applied successfully. Environment is ready."
else
  log "Finished with at least one failure — check the log above before syncing."
fi
exit "${status}"
