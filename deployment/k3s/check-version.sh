#!/usr/bin/env bash
#
# Prints which Airbyte version is actually deployed on this machine and
# compares it with EXPECTED_VERSION (default 2.2.0 = production cmcdatagw:
# chart airbyte-2.2.0 / app 2.2.0, installed there with abctl v0.30.4).
#
# Works for all 3 ways this repo deploys Airbyte:
#   - k3s on host  (Makefile DEPLOY_ENV=production, /etc/rancher/k3s/k3s.yaml)
#   - k3d          (Makefile DEPLOY_ENV=local, ~/.kube/config)
#   - abctl/kind   (production cmcdatagw, ~/.airbyte/abctl/abctl.kubeconfig)
#
# Usage:
#   ./check-version.sh
#   NAMESPACE=airbyte-abctl ./check-version.sh
#   KUBECONFIG=/path/to/kubeconfig EXPECTED_VERSION=2.2.0 ./check-version.sh
#
# Read-only: only runs helm list / kubectl get / image inspect.

set -uo pipefail

EXPECTED_VERSION="${EXPECTED_VERSION:-2.2.0}"
NAMESPACE="${NAMESPACE:-}"

section() { echo ""; echo "=== $* ==="; }
have() { command -v "$1" >/dev/null 2>&1; }

# --- pick a kubeconfig --------------------------------------------------------
if [ -z "${KUBECONFIG:-}" ]; then
  for kc in /etc/rancher/k3s/k3s.yaml "$HOME/.airbyte/abctl/abctl.kubeconfig" "$HOME/.kube/config"; do
    if [ -r "$kc" ]; then
      export KUBECONFIG="$kc"
      break
    fi
  done
fi

section "Tools"
for t in helm kubectl k3s k3d abctl docker; do
  if have "$t"; then
    case "$t" in
      helm)    echo "helm:    $(helm version --short 2>/dev/null)" ;;
      kubectl) echo "kubectl: $(kubectl version --client 2>/dev/null | head -1)" ;;
      k3s)     echo "k3s:     $(k3s --version 2>/dev/null | head -1)" ;;
      k3d)     echo "k3d:     $(k3d version 2>/dev/null | head -1)" ;;
      abctl)   echo "abctl:   $(abctl version 2>/dev/null | head -1)" ;;
      docker)  echo "docker:  $(docker version --format '{{.Server.Version}}' 2>/dev/null || echo 'daemon not reachable')" ;;
    esac
  fi
done
echo "KUBECONFIG=${KUBECONFIG:-<none>}"

if ! kubectl get nodes >/dev/null 2>&1; then
  echo ""
  echo "Cannot reach a Kubernetes cluster with KUBECONFIG=${KUBECONFIG:-<none>}"
  echo "(k3s: run with sudo or set KUBECONFIG=/etc/rancher/k3s/k3s.yaml; abctl: KUBECONFIG=~/.airbyte/abctl/abctl.kubeconfig)"
  exit 1
fi

section "Cluster nodes"
kubectl get nodes -o wide 2>/dev/null

# --- find the Airbyte namespace ----------------------------------------------
if [ -z "$NAMESPACE" ]; then
  NAMESPACE=$(helm list -A 2>/dev/null | awk 'NR>1 && $9 ~ /^airbyte-[0-9]/ {print $2; exit}')
  NAMESPACE="${NAMESPACE:-airbyte}"
fi

section "Helm releases"
helm list -A 2>/dev/null

CHART=$(helm list -n "$NAMESPACE" 2>/dev/null | awk 'NR>1 && $9 ~ /^airbyte-[0-9]/ {print $9; exit}')
APP_VERSION=$(helm list -n "$NAMESPACE" 2>/dev/null | awk 'NR>1 && $9 ~ /^airbyte-[0-9]/ {print $10; exit}')
CHART_VERSION="${CHART#airbyte-}"

section "Airbyte images running in namespace '$NAMESPACE'"
kubectl get pods -n "$NAMESPACE" \
  -o jsonpath='{range .items[*]}{range .spec.containers[*]}{.image}{"\n"}{end}{range .spec.initContainers[*]}{.image}{"\n"}{end}{end}' 2>/dev/null \
  | sort | uniq -c | sort -k2

section "Pod status"
kubectl get pods -n "$NAMESPACE" 2>/dev/null

# --- image labels (git revision baked in by Airbyte's build) -------------------
# k3s: containerd via `k3s crictl`; abctl/k3d: crictl inside the kind/k3d node container.
inspect_image() {
  local img="$1" out=""
  if have k3s; then
    out=$( (k3s crictl inspecti "$img" || sudo -n k3s crictl inspecti "$img") 2>/dev/null )
  fi
  if [ -z "$out" ] && have docker; then
    local node
    node=$(docker ps --format '{{.Names}}' 2>/dev/null | grep -E 'abctl-control-plane|k3d-.*-server-0' | head -1)
    [ -n "$node" ] && out=$(docker exec "$node" crictl inspecti "$img" 2>/dev/null)
  fi
  echo "$out"
}

section "Image build labels (airbyte/server)"
SERVER_IMAGE=$(kubectl get pods -n "$NAMESPACE" -o jsonpath='{range .items[*]}{.spec.containers[0].image}{"\n"}{end}' 2>/dev/null | grep -m1 'airbyte/server:')
if [ -n "$SERVER_IMAGE" ]; then
  INFO=$(inspect_image "$SERVER_IMAGE")
  if [ -n "$INFO" ]; then
    echo "$SERVER_IMAGE"
    echo "$INFO" | grep -E '"VERSION=|io.airbyte.git-revision|io.airbyte.version' | sed 's/^ */  /' | sort -u
    echo "  created: $(echo "$INFO" | grep -m1 '"created"' | sed -E 's/.*"created": "([^"]+)".*/\1/')"
  else
    echo "$SERVER_IMAGE (could not inspect - need root for k3s crictl, or docker access for kind/k3d)"
  fi
else
  echo "airbyte-server pod not found in namespace '$NAMESPACE'"
fi

section "Connector images cached on the node (source-*/destination-*)"
LIST=""
if have k3s; then
  LIST=$( (k3s crictl images || sudo -n k3s crictl images) 2>/dev/null )
fi
if [ -z "$LIST" ] && have docker; then
  node=$(docker ps --format '{{.Names}}' 2>/dev/null | grep -E 'abctl-control-plane|k3d-.*-server-0' | head -1)
  [ -n "$node" ] && LIST=$(docker exec "$node" crictl images 2>/dev/null)
fi
if [ -n "$LIST" ]; then
  echo "$LIST" | awk 'NR>1 && $1 ~ /(source|destination)-/ {print $1":"$2}' | sort -u
else
  echo "(could not list node images)"
fi

# --- verdict -----------------------------------------------------------------
section "Result"
echo "chart:    ${CHART:-<not installed>}"
echo "app:      ${APP_VERSION:-<not installed>}"
echo "expected: chart airbyte-${EXPECTED_VERSION} / app ${EXPECTED_VERSION}"
MISMATCH=$(kubectl get pods -n "$NAMESPACE" -o jsonpath='{range .items[*]}{range .spec.containers[*]}{.image}{"\n"}{end}{end}' 2>/dev/null \
  | grep -E '^(docker\.io/)?airbyte/(server|worker|workload-launcher|workload-api-server|cron|bootloader|connector-builder-server|container-orchestrator|connector-sidecar|webapp):' \
  | grep -v ":${EXPECTED_VERSION}\$" | sort -u)
if [ "$CHART_VERSION" = "$EXPECTED_VERSION" ] && [ "$APP_VERSION" = "$EXPECTED_VERSION" ] && [ -z "$MISMATCH" ]; then
  echo "OK - matches production (${EXPECTED_VERSION})"
  exit 0
fi
echo "MISMATCH - differs from production (${EXPECTED_VERSION})"
[ -n "$MISMATCH" ] && { echo "platform images not on ${EXPECTED_VERSION}:"; echo "$MISMATCH" | sed 's/^/  /'; }
exit 2
