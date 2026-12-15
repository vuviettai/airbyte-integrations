#!/usr/bin/env bash
#
# Ships the locally-built destination-mysql connector image to a remote Docker host over SSH,
# without needing a registry: it streams `docker save` output directly into `docker load` on the
# remote side (gzip-compressed in transit).
#
# On cmcdatagw, Airbyte runs via `abctl`, i.e. inside a `kind` (Kubernetes-in-Docker) cluster.
# The kind control-plane node runs its own containerd with its OWN separate image store - it does
# NOT see images sitting in the host's plain Docker daemon. So `docker load`-ing the image onto
# the host is not enough: Kubernetes pods on that node will fail to pull the image (ImagePullBackOff,
# since it isn't in any registry either) unless we also import it directly into that node's
# containerd store. This script does both steps.
#
# Prerequisites:
#   - The image must already exist locally, built for the TARGET platform, not just your dev
#     machine's (run scripts/build-image.sh first - it builds linux/amd64 by default).
#   - The SSH host alias must be reachable and resolve to a user that can run `docker load` and
#     `docker exec` into the kind node container (see ~/.ssh/config; default alias: "cmcdatagw").
#
# Usage:
#   scripts/deploy-image.sh [version] [ssh_host_alias] [kind_node_container]
#
# Examples:
#   scripts/deploy-image.sh                     # deploys the version from metadata.yaml to cmcdatagw
#   scripts/deploy-image.sh 2.0.0                # deploys an explicit version to cmcdatagw
#   scripts/deploy-image.sh 2.0.0 cmcdatagw      # same, explicit host too
#   scripts/deploy-image.sh 2.0.0 cmcdatagw airbyte-abctl-control-plane   # explicit kind node name

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CONNECTOR_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"

IMAGE_NAME="airbyte/destination-mysql"
VERSION="${1:-$(grep -m1 'dockerImageTag:' "$CONNECTOR_DIR/metadata.yaml" | awk '{print $2}')}"
SSH_HOST="${2:-cmcdatagw}"
KIND_NODE="${3:-airbyte-abctl-control-plane}"

if [ -z "$VERSION" ]; then
  echo "Could not determine a version. Pass one explicitly: scripts/deploy-image.sh <version> [ssh_host_alias] [kind_node_container]" >&2
  exit 1
fi

IMAGE_REF="$IMAGE_NAME:$VERSION"

if ! docker image inspect "$IMAGE_REF" >/dev/null 2>&1; then
  echo "Local image $IMAGE_REF not found. Build it first: scripts/build-image.sh $VERSION" >&2
  exit 1
fi

LOCAL_ARCH="$(docker inspect "$IMAGE_REF" --format '{{.Architecture}}')"
if [ "$LOCAL_ARCH" != "amd64" ]; then
  echo "WARNING: local image $IMAGE_REF is built for '$LOCAL_ARCH', but cmcdatagw is amd64." >&2
  echo "         It will likely fail with 'exec format error' once running. Rebuild with:" >&2
  echo "         scripts/build-image.sh $VERSION linux/amd64" >&2
  read -r -p "Continue deploying anyway? [y/N] " confirm
  [ "$confirm" = "y" ] || [ "$confirm" = "Y" ] || exit 1
fi

echo "==> Verifying SSH connectivity to '$SSH_HOST'..."
ssh -o ConnectTimeout=10 "$SSH_HOST" 'docker version >/dev/null' \
  || { echo "Could not reach '$SSH_HOST' or docker is not usable there." >&2; exit 1; }

echo "==> Streaming $IMAGE_REF to '$SSH_HOST' (docker save | gzip | ssh | gunzip | docker load)..."
docker save "$IMAGE_REF" | gzip | ssh "$SSH_HOST" 'gunzip | docker load'

echo "==> Verifying image landed on '$SSH_HOST' Docker daemon:"
ssh "$SSH_HOST" "docker images $IMAGE_NAME"

echo "==> Checking for a kind control-plane node ('$KIND_NODE') to import the image into..."
if ssh "$SSH_HOST" "docker inspect '$KIND_NODE' >/dev/null 2>&1"; then
  echo "==> Importing $IMAGE_REF into '$KIND_NODE' containerd (k8s.io namespace)..."
  ssh "$SSH_HOST" "docker save '$IMAGE_REF' | docker exec -i '$KIND_NODE' ctr -n k8s.io images import -"

  echo "==> Verifying image is visible to the node's containerd:"
  ssh "$SSH_HOST" "docker exec '$KIND_NODE' crictl images 2>/dev/null | grep -i destination-mysql || true"
else
  echo "No container named '$KIND_NODE' found on '$SSH_HOST' - skipping the kind/containerd import step."
  echo "(This is fine if Airbyte on that host isn't running via abctl/kind; otherwise pass the"
  echo " correct node container name as the 3rd argument.)"
fi

echo "==> Done. Deployed $IMAGE_REF to $SSH_HOST."
