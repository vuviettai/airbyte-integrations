#!/usr/bin/env bash
#
# fix-ssl-trust.sh
#
# Fixes: airbyte_cdk...DefaultBackoffException: SSLError ...
#        CERTIFICATE_VERIFY_FAILED: unable to get local issuer certificate
#
# Cause: the target API server does not send its intermediate CA certificate
# in the TLS handshake (only the leaf cert). Browsers hide this because they
# fetch the missing intermediate themselves via AIA chasing; Python's
# requests/urllib3 (used by the Airbyte CDK) does not, so it fails.
#
# What this script does, for a given host:port:
#   1. Downloads the leaf certificate presented by the server.
#   2. Checks whether it already verifies against the system trust store.
#   3. If not, pulls the missing intermediate cert(s) from the certificate's
#      "Authority Information Access / CA Issuers" URL(s).
#   4. Rebuilds the Airbyte manifest-only connector image
#      (airbyte/source-declarative-manifest:<tag>) with those intermediates
#      added to the trust store, and points requests/certifi at that store.
#   5. Verifies the fix inside the patched image.
#   6. Loads the patched image into the abctl Kind cluster's containerd so
#      Airbyte check/discover/read jobs pick it up (imagePullPolicy:
#      IfNotPresent means it won't be re-pulled from Docker Hub).
#
# Must run on the host where `abctl` / docker / the Kind node container live
# (e.g. the box you SSH into to manage Airbyte), as a user that can run
# docker.
#
# Usage:
#   ./fix-ssl-trust.sh <host> <port> [image[:tag]] [kind-container]
#
# Example:
#   ./fix-ssl-trust.sh nguoikhuyettat.moh.gov.vn 10001
#   ./fix-ssl-trust.sh nguoikhuyettat.moh.gov.vn 10001 \
#       airbyte/source-declarative-manifest:7.23.7 airbyte-abctl-control-plane
#
# Notes:
#   - If the server uses a fully private/internal CA (no public AIA URL, or
#     AIA download fails), this script cannot auto-fetch the cert. Drop the
#     .crt/.pem file(s) into a local ./manual-certs/<host>/ directory before
#     running, and the script will pick them up in addition to (or instead
#     of) the AIA-downloaded ones.
#   - The real, durable fix is asking the API owner to serve the full
#     certificate chain. This script is a client-side workaround.

set -euo pipefail

HOST="${1:?usage: $0 <host> <port> [image:tag] [kind-container]}"
PORT="${2:?usage: $0 <host> <port> [image:tag] [kind-container]}"
IMAGE="${3:-airbyte/source-declarative-manifest:7.23.7}"
KIND_CONTAINER="${4:-airbyte-abctl-control-plane}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MANUAL_CERTS_DIR="${SCRIPT_DIR}/manual-certs/${HOST}"

WORKDIR="$(mktemp -d)"
trap 'rm -rf "${WORKDIR}"' EXIT
mkdir -p "${WORKDIR}/certs"

log()  { echo "==> $*"; }
warn() { echo "!!  $*" >&2; }

log "[1/6] Fetching leaf certificate from ${HOST}:${PORT}"
if ! HANDSHAKE_OUTPUT="$(echo | openssl s_client -connect "${HOST}:${PORT}" -servername "${HOST}" 2>&1)"; then
  :
fi
echo "${HANDSHAKE_OUTPUT}" | openssl x509 > "${WORKDIR}/leaf.pem" 2>/dev/null || {
  warn "Could not extract a certificate from the TLS handshake with ${HOST}:${PORT}."
  warn "Check connectivity/firewall first (this is a different failure mode)."
  exit 1
}

log "[2/6] Checking whether the system trust store already verifies the chain"
if echo "${HANDSHAKE_OUTPUT}" | grep -q 'Verify return code: 0 (ok)'; then
  log "Chain already verifies. Nothing to do."
  exit 0
fi

log "[3/6] Extracting 'CA Issuers' URL(s) from the AIA extension"
mapfile -t AIA_URLS < <(openssl x509 -in "${WORKDIR}/leaf.pem" -text -noout 2>/dev/null \
  | grep -oE 'CA Issuers - URI:\S+' | cut -d: -f2- )

n=0
if [ "${#AIA_URLS[@]}" -eq 0 ]; then
  warn "No CA Issuers URL found in the certificate (likely a private/internal CA)."
else
  for url in "${AIA_URLS[@]}"; do
    n=$((n + 1))
    log "    Downloading intermediate cert: ${url}"
    if ! curl -fsSL "${url}" -o "${WORKDIR}/certs/aia-${n}.raw"; then
      warn "    Failed to download ${url}, skipping."
      continue
    fi
    if openssl x509 -in "${WORKDIR}/certs/aia-${n}.raw" -inform DER \
        -out "${WORKDIR}/certs/aia-${n}.crt" -outform PEM 2>/dev/null; then
      :
    else
      cp "${WORKDIR}/certs/aia-${n}.raw" "${WORKDIR}/certs/aia-${n}.crt"
    fi
    rm -f "${WORKDIR}/certs/aia-${n}.raw"
  done
fi

if [ -d "${MANUAL_CERTS_DIR}" ]; then
  log "    Also including manually provided certs from ${MANUAL_CERTS_DIR}"
  cp "${MANUAL_CERTS_DIR}"/*.crt "${WORKDIR}/certs/" 2>/dev/null || true
  cp "${MANUAL_CERTS_DIR}"/*.pem "${WORKDIR}/certs/" 2>/dev/null || true
fi

if [ -z "$(ls -A "${WORKDIR}/certs" 2>/dev/null)" ]; then
  warn "No certificate could be obtained automatically or manually."
  warn "Put the missing CA cert(s) as .crt/.pem files under: ${MANUAL_CERTS_DIR}"
  warn "then re-run this script."
  exit 1
fi

log "[4/6] Building patched image ${IMAGE} with $(ls "${WORKDIR}/certs" | wc -l | tr -d ' ') extra CA cert(s)"
cat > "${WORKDIR}/Dockerfile" <<EOF
FROM ${IMAGE}
USER root
COPY certs/*.crt /usr/local/share/ca-certificates/
RUN update-ca-certificates
ENV REQUESTS_CA_BUNDLE=/etc/ssl/certs/ca-certificates.crt
ENV SSL_CERT_FILE=/etc/ssl/certs/ca-certificates.crt
EOF
docker build -t "${IMAGE}" "${WORKDIR}"

log "[5/6] Verifying the fix inside the patched image"
docker run --rm --entrypoint python3 "${IMAGE}" -c "
import sys
import requests
try:
    requests.get('https://${HOST}:${PORT}/', timeout=10)
except requests.exceptions.SSLError as e:
    print('STILL FAILING:', e)
    sys.exit(1)
except Exception as e:
    # any non-SSL error (404, connection refused by the app layer, etc.)
    # means the TLS handshake + cert verification succeeded.
    print('SSL trust OK (app-level response/error, ignored):', type(e).__name__, e)
else:
    print('SSL trust OK (got a response)')
"

log "[6/6] Loading patched image into Kind node containerd (${KIND_CONTAINER})"
if docker ps --format '{{.Names}}' | grep -qx "${KIND_CONTAINER}"; then
  docker save "${IMAGE}" | docker exec -i "${KIND_CONTAINER}" ctr -n k8s.io images import -
  log "Imported into containerd namespace k8s.io of ${KIND_CONTAINER}."
else
  log "Kind container '${KIND_CONTAINER}' not running/found (docker-compose deployment?)."
  log "The locally built image tag is already what docker/compose will use directly."
fi

log "Done. Re-run 'Test'/sync on the affected Source(s) in the Airbyte UI."
