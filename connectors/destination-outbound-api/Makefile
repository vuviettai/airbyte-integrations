# Build destination-outbound-api and load it into the local k3d cluster
# (deployment/Makefile's `make local`) - for macOS/local dev.
#
# Platform defaults to THIS machine's arch: k3d nodes run natively under
# Docker Desktop, so on Apple Silicon the image must be linux/arm64 - the
# scripts/build-image.sh default of linux/amd64 is for shipping to an
# x86_64 server (see scripts/deploy-image.sh local/remote).
#
# Override e.g.
#   make build VERSION=0.1.1 PLATFORM=linux/amd64

CONNECTOR_DIR := $(abspath $(dir $(realpath $(firstword $(MAKEFILE_LIST)))))
IMAGE ?= airbyte/destination-outbound-api
VERSION ?= $(shell awk '/dockerImageTag:/{print $$2; exit}' $(CONNECTOR_DIR)/metadata.yaml)
PLATFORM ?= linux/$(shell uname -m | sed -e 's/x86_64/amd64/' -e 's/aarch64/arm64/')
K3D_CLUSTER_NAME ?= airbyte-local

.PHONY: help all build load

help:
	@echo "make all    build + load (macOS/local dev)"
	@echo "make build  Build $(IMAGE):$(VERSION) for $(PLATFORM)"
	@echo "make load   Import that image into the k3d cluster '$(K3D_CLUSTER_NAME)'"

all: build load

build:
	@command -v docker >/dev/null || { echo "docker not found - install Docker Desktop"; exit 1; }
	@command -v java >/dev/null || { echo "java not found - Gradle needs a JDK (e.g. brew install openjdk@21)"; exit 1; }
	@test -n "$(VERSION)" || { echo "Could not read dockerImageTag from $(CONNECTOR_DIR)/metadata.yaml"; exit 1; }
	"$(CONNECTOR_DIR)/scripts/build-image.sh" "$(VERSION)" "$(PLATFORM)"

# k3d nodes have their own containerd image store - an image only in Docker
# Desktop is invisible to pods (ImagePullBackOff), so import it explicitly.
load:
	"$(CONNECTOR_DIR)/scripts/deploy-image.sh" local "$(VERSION)" "$(K3D_CLUSTER_NAME)"
	@echo ""
	@echo "Register in the Airbyte UI: Settings -> Destinations -> New connector"
	@echo "  image: $(IMAGE)   tag: $(VERSION)"
