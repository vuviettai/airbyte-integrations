#!/usr/bin/env bash
#
# Makes the locally-built destination-outbound-api connector image available to an Airbyte
# Kubernetes cluster, without needing a registry. Two targets:
#
#   local  - the k3d cluster created by `make local` in deployment/Makefile (K3D_CLUSTER_NAME,
#            default `airbyte-local`). k3d nodes are Docker containers with their OWN containerd
#            image store, so the image sitting in your local Docker daemon is invisible to pods
#            until it is copied in with `k3d image import`.
#
#   remote - a remote Docker host over SSH: streams `docker save` output directly into
#            `docker load` on the remote side (gzip-compressed in transit), then imports it into
#            the cluster's containerd store:
#              * abctl (kind): if a kind control-plane node container exists (default
#                `airbyte-abctl-control-plane`), import via `docker exec <node> ctr ...`.
#              * k3s (`make production` in deployment/Makefile): if `k3s` is installed, import via
#                `sudo -n k3s ctr ...` (needs passwordless sudo for the SSH user).
#            Without either, Kubernetes pods fail with ImagePullBackOff, since the image isn't in
#            any registry. Both steps are skipped if neither is found (e.g. docker-compose).
#
# Prerequisites:
#   - The image must already exist locally, built for the TARGET cluster's platform (run
#     scripts/build-image.sh first - it builds linux/amd64 by default; for a local k3d cluster on
#     an Apple Silicon Mac, build linux/arm64 instead).
#   - local:  `k3d` installed and the cluster already created (`make local` / `make local-cluster-up`).
#   - remote: the SSH host alias must be reachable and resolve to a user that can run
#     `docker load` and `docker exec` into the kind node container (see ~/.ssh/config). No default
#     host is baked in here - pass the target explicitly (3rd argument, or $DEPLOY_SSH_HOST).
#
# Usage:
#   scripts/deploy-image.sh local  [version] [k3d_cluster_name]
#   scripts/deploy-image.sh remote [version] <ssh_host_alias> [kind_node_container]
#
# The target can also come from $DEPLOY_TARGET (local|remote). For backward compatibility, if the
# first argument is neither `local` nor `remote`, the old form is assumed (remote):
#   scripts/deploy-image.sh [version] <ssh_host_alias> [kind_node_container]
#
# Examples:
#   scripts/deploy-image.sh local                             # version from metadata.yaml, cluster airbyte-local
#   scripts/deploy-image.sh local 0.1.0 my-k3d-cluster        # explicit version + k3d cluster
#   scripts/deploy-image.sh remote 0.1.0 cmcdatagw            # explicit version + host
#   scripts/deploy-image.sh remote "" cmcdatagw               # version from metadata.yaml
#   scripts/deploy-image.sh remote 0.1.0 cmcdatagw kind-node  # explicit kind node container name
#   DEPLOY_SSH_HOST=cmcdatagw scripts/deploy-image.sh remote 0.1.0  # host via env var instead

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
CONNECTOR_DIR="$(cd "$SCRIPT_DIR/.." && pwd -P)"

IMAGE_NAME="airbyte/destination-outbound-api"

case "${1:-}" in
  local|remote)
    TARGET="$1"
    shift
    ;;
  -h|--help)
    sed -n '2,/^$/p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
    exit 0
    ;;
  *)
    TARGET="${DEPLOY_TARGET:-remote}"
    ;;
esac

if [ "$TARGET" != "local" ] && [ "$TARGET" != "remote" ]; then
  echo "Unknown target '$TARGET' (from \$DEPLOY_TARGET). Use 'local' or 'remote'." >&2
  exit 1
fi

VERSION="${1:-$(grep -m1 'dockerImageTag:' "$CONNECTOR_DIR/metadata.yaml" | awk '{print $2}')}"

if [ -z "$VERSION" ]; then
  echo "Could not determine a version. Pass one explicitly: scripts/deploy-image.sh $TARGET <version> ..." >&2
  exit 1
fi

IMAGE_REF="$IMAGE_NAME:$VERSION"

if ! docker image inspect "$IMAGE_REF" >/dev/null 2>&1; then
  echo "Local image $IMAGE_REF not found. Build it first: scripts/build-image.sh $VERSION" >&2
  exit 1
fi

# Warns (and asks to continue) if the image architecture doesn't match the target's.
check_arch() {
  local expected="$1"
  local image_arch
  image_arch="$(docker inspect "$IMAGE_REF" --format '{{.Architecture}}')"
  if [ "$image_arch" != "$expected" ]; then
    echo "WARNING: local image $IMAGE_REF is built for '$image_arch', but the $TARGET target is '$expected'." >&2
    echo "         This will likely fail with 'exec format error'." >&2
    echo "         Rebuild with: scripts/build-image.sh $VERSION linux/$expected" >&2
    read -r -p "Continue deploying anyway? [y/N] " confirm
    [ "$confirm" = "y" ] || [ "$confirm" = "Y" ] || exit 1
  fi
}

deploy_local() {
  local cluster="${1:-${K3D_CLUSTER_NAME:-airbyte-local}}"

  command -v k3d >/dev/null || { echo "k3d not found - install with: brew install k3d" >&2; exit 1; }

  if ! k3d cluster list 2>/dev/null | awk 'NR>1 {print $1}' | grep -qx "$cluster"; then
    echo "k3d cluster '$cluster' not found. Create it first (deployment/: make local-cluster-up)," >&2
    echo "or pass the cluster name: scripts/deploy-image.sh local $VERSION <k3d_cluster_name>" >&2
    exit 1
  fi

  # k3d nodes run on the local Docker daemon, so they share its architecture.
  check_arch "$(docker version --format '{{.Server.Arch}}')"

  echo "==> Importing $IMAGE_REF into k3d cluster '$cluster'..."
  k3d image import "$IMAGE_REF" --cluster "$cluster"

  echo "==> Verifying image is visible to the cluster's containerd:"
  docker exec "k3d-$cluster-server-0" crictl images 2>/dev/null | grep -i destination-outbound-api || true

  echo "==> Done. Deployed $IMAGE_REF to local k3d cluster '$cluster'."
}

deploy_remote() {
  local ssh_host="${1:-${DEPLOY_SSH_HOST:-}}"
  local kind_node="${2:-airbyte-abctl-control-plane}"

  if [ -z "$ssh_host" ]; then
    echo "No SSH host given. Pass one explicitly, or set \$DEPLOY_SSH_HOST:" >&2
    echo "  scripts/deploy-image.sh remote $VERSION <ssh_host_alias>" >&2
    exit 1
  fi

  check_arch amd64

  echo "==> Verifying SSH connectivity to '$ssh_host'..."
  ssh -o ConnectTimeout=10 "$ssh_host" 'docker version >/dev/null' \
    || { echo "Could not reach '$ssh_host' or docker is not usable there." >&2; exit 1; }

  echo "==> Streaming $IMAGE_REF to '$ssh_host' (docker save | gzip | ssh | gunzip | docker load)..."
  docker save "$IMAGE_REF" | gzip | ssh "$ssh_host" 'gunzip | docker load'

  echo "==> Verifying image landed on '$ssh_host' Docker daemon:"
  ssh "$ssh_host" "docker images $IMAGE_NAME"

  echo "==> Checking for a kind control-plane node ('$kind_node') or k3s to import the image into..."
  if ssh "$ssh_host" "docker inspect '$kind_node' >/dev/null 2>&1"; then
    echo "==> Importing $IMAGE_REF into '$kind_node' containerd (k8s.io namespace)..."
    ssh "$ssh_host" "docker save '$IMAGE_REF' | docker exec -i '$kind_node' ctr -n k8s.io images import -"

    echo "==> Verifying image is visible to the node's containerd:"
    ssh "$ssh_host" "docker exec '$kind_node' crictl images 2>/dev/null | grep -i destination-outbound-api || true"
  elif ssh "$ssh_host" "command -v k3s >/dev/null 2>&1"; then
    echo "==> Importing $IMAGE_REF into k3s containerd (k8s.io namespace)..."
    ssh "$ssh_host" "docker save '$IMAGE_REF' | sudo -n k3s ctr -n k8s.io images import -" \
      || { echo "k3s import failed - the SSH user needs passwordless sudo for 'k3s ctr'." >&2; exit 1; }

    echo "==> Verifying image is visible to k3s containerd:"
    ssh "$ssh_host" "sudo -n k3s crictl images 2>/dev/null | grep -i destination-outbound-api || true"
  else
    echo "No container named '$kind_node' and no k3s found on '$ssh_host' - skipping the containerd import step."
    echo "(This is fine if Airbyte on that host isn't running on Kubernetes; for abctl/kind with a"
    echo " different node name, pass it as the 4th argument.)"
  fi

  echo "==> Done. Deployed $IMAGE_REF to $ssh_host."
}

case "$TARGET" in
  local)  deploy_local "${2:-}" ;;
  remote) deploy_remote "${2:-}" "${3:-}" ;;
esac
