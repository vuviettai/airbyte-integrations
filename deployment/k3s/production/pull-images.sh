#!/usr/bin/env bash
#
# Pre-pulls every container image this Airbyte install needs, one at a time,
# via k3s's own containerd (not docker - this host has no Docker daemon).
# Useful when the network is flaky enough that a pull failing mid-helm-hook
# (which just times out with no indication of *which* image failed) is hard
# to debug - this pulls each image individually and prints exactly which one
# failed, if any, so you can retry just that one.
#
# Usage:
#   ./pull-images.sh
#   (needs values-host.rendered.yaml already present - run
#   `make -f Makefile.host render-values` first if you haven't run
#   `make -f Makefile.host install` yet)

set -euo pipefail

NAMESPACE="${NAMESPACE:-airbyte}"
RELEASE_NAME="${RELEASE_NAME:-airbyte}"
CHART_VERSION="${CHART_VERSION:-2.2.0}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

test -f values-host.rendered.yaml || {
  echo "values-host.rendered.yaml not found - run 'make -f Makefile.host render-values' first" >&2
  exit 1
}

command -v helm >/dev/null || { echo "helm not found - run 'make -f Makefile.host install-deps' first" >&2; exit 1; }

echo "======================================"
echo " Extracting image list from the chart"
echo "======================================"
IMAGES=$(helm template "$RELEASE_NAME" airbyte/airbyte --version "$CHART_VERSION" -n "$NAMESPACE" -f values-host.rendered.yaml \
  | grep -oE '(image: ".*"|image: [^ ]+)' \
  | sed -E 's/^image: "?//; s/"$//' \
  | grep -v '^airbyte/utils:' \
  | sort -u)
# airbyte/utils is excluded: it backs the "helm test" hook pod
# (templates/tests/test-webapp.yaml, hook type "test", only runs on
# `helm test`, never on install/upgrade) and its pinned tag (chart
# appVersion, e.g. 2.2.0) has never actually been published for that repo
# on Docker Hub (only "latest" exists there) - pulling it always 404s.

echo "$IMAGES"
echo ""

FAILED=()
for img in $IMAGES; do
  # ctr needs a fully-qualified registry host; unlike docker/kubectl it
  # won't implicitly default a bare "org/repo:tag" ref to docker.io.
  case "$img" in
    *.io/*|*.com/*) fq="$img" ;;
    *)              fq="docker.io/$img" ;;
  esac

  # DNS on this host has been intermittently flaky ("lookup ...: Try again")
  # across both docker.io and quay.io - a transient resolver hiccup, not a
  # per-registry outage - so retry a few times before giving up on an image.
  ok=false
  for attempt in 1 2 3; do
    echo "=== pulling $fq (attempt $attempt/3) ==="
    if sudo k3s ctr images pull "$fq"; then
      ok=true
      break
    fi
    sleep 5
  done
  if [ "$ok" = false ]; then
    echo ">>> FAILED: $fq (after 3 attempts)"
    FAILED+=("$fq")
  fi
done

echo ""
echo "======================================"
echo " Cached images"
echo "======================================"
sudo k3s ctr images ls | grep -E 'airbyte|minio|temporal' || true

if [ "${#FAILED[@]}" -gt 0 ]; then
  echo ""
  echo "Failed to pull (retry individually - network was likely flaky mid-pull):"
  printf '  %s\n' "${FAILED[@]}"
  exit 1
fi

echo ""
echo "All images cached. Now run: make -f Makefile.host install"
