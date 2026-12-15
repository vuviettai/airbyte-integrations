#!/usr/bin/env bash
#
# Builds the destination-outbound-api connector Docker image using the repo's Gradle build
# (this compiles the connector and produces the Docker build context via the
# airbyte-connector-docker-convention Gradle plugin), then does a SECOND, explicit
# `docker buildx build --platform linux/amd64` pass to produce the actual deployable image.
#
# Why the second pass: Gradle's own `dockerBuildx` task builds for the *local* machine's
# architecture with no --platform override. If you build on an Apple Silicon Mac (arm64) and
# deploy to an x86_64 server, the resulting image fails at runtime with "exec format error" - it
# silently "works" locally (docker run picks the native image) and only breaks once it reaches
# the remote host. Building explicitly for linux/amd64 avoids that footgun regardless of what
# machine this script runs on.
#
# This connector's ONLY real copy lives inside the full Airbyte monorepo checkout (Gradle needs
# it there, via project references to the CDK toolkits). The path this workspace also keeps at
# airbyte-integrations/connectors/destination-outbound-api (top level, outside the nested
# `airbyte/` checkout) is a SYMLINK into that checkout, not a separate copy - so this script can
# be run from either path and always builds/edits the same files. `pwd -P` below resolves the
# symlink to the real physical path so REPO_ROOT always lands on the monorepo checkout regardless
# of which path was used to invoke this script.
#
# Usage:
#   scripts/build-image.sh [version] [platform]
#
# [version]  defaults to the dockerImageTag currently set in metadata.yaml.
# [platform] defaults to linux/amd64. Override if deploying elsewhere (e.g. linux/arm64).
#
# Example:
#   scripts/build-image.sh 0.1.0
#   scripts/build-image.sh 0.1.0 linux/arm64

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
CONNECTOR_DIR="$(cd "$SCRIPT_DIR/.." && pwd -P)"
# Repo root: airbyte-integrations/connectors/destination-outbound-api -> up 3 levels
REPO_ROOT="$(cd "$CONNECTOR_DIR/../../.." && pwd -P)"

IMAGE_NAME="airbyte/destination-outbound-api"
DEV_TAG="dev"
VERSION="${1:-$(grep -m1 'dockerImageTag:' "$CONNECTOR_DIR/metadata.yaml" | awk '{print $2}')}"
PLATFORM="${2:-linux/amd64}"

if [ -z "$VERSION" ]; then
  echo "Could not determine a version. Pass one explicitly: scripts/build-image.sh <version>" >&2
  exit 1
fi

if [ ! -f "$REPO_ROOT/gradlew" ]; then
  echo "Could not find a buildable Airbyte monorepo checkout (no gradlew at '$REPO_ROOT')." >&2
  echo "This connector can only be built from inside a full Airbyte OSS monorepo checkout." >&2
  exit 1
fi

echo "==> Compiling + preparing Docker build context via Gradle (repo root: $REPO_ROOT)"
(
  cd "$REPO_ROOT"
  ./gradlew ":airbyte-integrations:connectors:destination-outbound-api:build" -x test -x integrationTest -x integrationTestJava --console=plain
)

DOCKER_CONTEXT="$CONNECTOR_DIR/build/airbyte/docker"
BUILD_ARGS_FILE="$CONNECTOR_DIR/build/docker/buildArgs.properties"

if [ ! -d "$DOCKER_CONTEXT" ] || [ ! -f "$BUILD_ARGS_FILE" ]; then
  echo "Expected Gradle-generated Docker context not found at $DOCKER_CONTEXT (or missing $BUILD_ARGS_FILE)." >&2
  echo "The Gradle plugin layout may have changed - check airbyte-connector-docker-convention.gradle." >&2
  exit 1
fi

# Turn buildArgs.properties (KEY=VALUE lines) into repeated --build-arg flags.
BUILD_ARG_FLAGS=()
while IFS='=' read -r key value; do
  [ -z "$key" ] && continue
  BUILD_ARG_FLAGS+=(--build-arg "${key}=${value}")
done < "$BUILD_ARGS_FILE"

echo "==> Building $IMAGE_NAME:$VERSION for platform $PLATFORM (buildx, loaded into local Docker)"
docker buildx build \
  --platform "$PLATFORM" \
  "${BUILD_ARG_FLAGS[@]}" \
  --tag "$IMAGE_NAME:$VERSION" \
  --tag "$IMAGE_NAME:$DEV_TAG" \
  --load \
  "$DOCKER_CONTEXT"

echo "==> Done. Local images:"
docker images "$IMAGE_NAME"
docker inspect "$IMAGE_NAME:$VERSION" --format 'Built for: {{.Os}}/{{.Architecture}}'
