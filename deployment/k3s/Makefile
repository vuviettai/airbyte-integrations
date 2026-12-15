# Airbyte on Kubernetes - one Makefile, two very different setups because
# real k3s (systemd, needs Linux + sudo) can't run on a macOS/Windows dev
# machine, and local dev has no need for a real external database:
#
#   DEPLOY_ENV=local      - `make local` creates a k3d cluster (Kubernetes
#                           in Docker - works on macOS, no sudo) and installs
#                           Airbyte with values.local.yaml, which leaves
#                           Postgres as the chart's own bundled `postgresql`
#                           subchart (a pod inside the cluster) - no external
#                           DB, no networking to configure.
#   DEPLOY_ENV=production - `make production` installs real k3s directly on
#                           this Linux host (needs sudo, see install-k3s.sh -
#                           same mechanism as production/Makefile.host, the
#                           proven-working reference). Postgres is external;
#                           values.template.yaml is rendered via envsubst
#                           from .env's PG_* values.
#
# Everything past cluster bootstrap + values selection (install, status,
# logs-*, ...) is identical for both.
#
# Requires .env (copy from .env.dev for local, .env.example for production).
# See `make help`.

-include .env

DEPLOY_ENV ?= local
NAMESPACE ?= airbyte
RELEASE_NAME ?= airbyte
PORT ?= 8000
K3D_CLUSTER_NAME ?= airbyte-local
# MinIO closed anonymous pulls on quay.io/minio/minio (2026-09-24, every
# tag) - see values.local.yaml/values.template.yaml. Keep this in sync with
# both.
MINIO_IMAGE ?= docker.io/airbyte/minio:RELEASE.2023-11-20T22-40-07Z
# Pinned chart version - see production/Makefile.host for why
# https://airbytehq.github.io/charts (not the legacy .../helm-charts repo).
CHART_VERSION ?= 2.2.0
KUBECONFIG_FILE ?= $(HOME)/.kube/config
# helm's default 5m isn't enough on a slow/flaky host: the pre-install hook
# pods (airbyte-bootloader, airbyte-minio) sit in ContainerCreating while
# their images pull, and helm gives up before they even start.
HELM_TIMEOUT ?= 20m

export KUBECONFIG=$(KUBECONFIG_FILE)

.PHONY: help local production local-cluster-up local-cluster-down install-deps install-k3s \
	uninstall-k3s host-ip wait-cluster create-namespace render-values install upgrade uninstall \
	status version logs-server logs-worker logs-temporal logs-bootloader logs-postgresql \
	fixup-minio expose-server port-forward credentials \
	services deployments all describe events start

help:
	@echo "Airbyte on Kubernetes - local (k3d + bundled Postgres pod, no sudo) or"
	@echo "production (real k3s + external Postgres, needs sudo)"
	@echo ""
	@echo "Current DEPLOY_ENV: $(DEPLOY_ENV)  (set in .env)"
	@echo ""
	@echo "make local              cp .env.dev -> .env (if missing) + k3d cluster + install, UI at :30800 (no sudo, values.local.yaml)"
	@echo "make production         Requires .env with DEPLOY_ENV=production filled in, then install-deps + install-k3s (sudo) + install"
	@echo "make local-cluster-up   Create the k3d cluster used by 'make local' (needs Docker, no sudo)"
	@echo "make local-cluster-down Delete that k3d cluster (also removes the bundled Postgres data)"
	@echo "make install-deps       Install helm if missing (needs sudo, one-time - production only)"
	@echo "make install-k3s        Install k3s on this host (needs sudo, one-time - production only)"
	@echo "make uninstall-k3s      Remove k3s from this host"
	@echo "make host-ip            Show the IP pods must use to reach this host (production)"
	@echo "make create-namespace   Create namespace"
	@echo "make install            local: values.local.yaml. production: render .env -> values.rendered.yaml. helm install/upgrade"
	@echo "make upgrade            Same as install (helm upgrade --install)"
	@echo "make uninstall          Uninstall Airbyte (keeps the cluster running)"
	@echo "make expose-server      NodePort Service on :30800 for airbyte-server"
	@echo "make status             Show pod status"
	@echo "make credentials        Show the auto-generated instance admin password"
	@echo "make start              install-deps + install-k3s + install"

# Convenience entrypoints.
#
# local: no sudo anywhere - k3d runs as your own user, and Postgres is just
# another pod the chart manages (values.local.yaml). Only production needs
# sudo, to install real k3s as a systemd service on the target Linux host.
local:
	@cp -n .env.dev .env 2>/dev/null || true
	$(MAKE) local-cluster-up
	$(MAKE) wait-cluster
	$(MAKE) install
	$(MAKE) status
	@echo ""
	@echo "Airbyte UI: http://localhost:30800 (NodePort mapped by k3d - no port-forward needed)"

production:
	@test -f .env || { echo ".env not found - copy .env.example to .env, set DEPLOY_ENV=production and fill in real PG_* values first"; exit 1; }
	@grep -q '^DEPLOY_ENV=production' .env || echo "Warning: .env's DEPLOY_ENV is not 'production' - edit .env if that's unintended"
	$(MAKE) start

# k3d runs Kubernetes nodes as plain Docker containers - works on macOS/Linux
# dev machines without sudo or a Linux-only systemd service like k3s.
# `k3d cluster create` merges its kubeconfig into KUBECONFIG_FILE and sets
# the current context automatically.
local-cluster-up:
	@command -v k3d >/dev/null || { echo "k3d not found - install with: brew install k3d"; exit 1; }
	@if k3d cluster list 2>/dev/null | awk '{print $$1}' | grep -qx "$(K3D_CLUSTER_NAME)"; then \
		echo "k3d cluster '$(K3D_CLUSTER_NAME)' already exists"; \
	else \
		k3d cluster create $(K3D_CLUSTER_NAME) --agents 1 -p "30800:30800@loadbalancer"; \
	fi

local-cluster-down:
	k3d cluster delete $(K3D_CLUSTER_NAME) || true

install-deps:
	@command -v helm >/dev/null && echo "helm already installed: $$(helm version --short)" || { \
		echo "Installing helm..."; \
		curl -fsSL https://raw.githubusercontent.com/helm/helm/main/scripts/get-helm-3 -o /tmp/get_helm.sh; \
		chmod 700 /tmp/get_helm.sh; \
		sudo /tmp/get_helm.sh; \
		rm -f /tmp/get_helm.sh; \
	}
	@command -v envsubst >/dev/null && echo "envsubst already installed" || echo "envsubst missing - install gettext-base (apt) or gettext (yum/dnf)"

install-k3s:
	sudo ./install-k3s.sh

uninstall-k3s:
	sudo ./install-k3s.sh uninstall

host-ip:
	./install-k3s.sh host-ip

wait-cluster:
	@echo "Waiting for Kubernetes API..."
	@until kubectl get nodes >/dev/null 2>&1; do \
		echo "  ... API not ready yet, retrying in 2s"; \
		sleep 2; \
	done
	kubectl get nodes

create-namespace:
	kubectl create namespace $(NAMESPACE) --dry-run=client -o yaml | kubectl apply -f -

# Production only: PG_HOST left blank falls back to `hostname -I`
# (Linux-only, for when Postgres runs on the same host as k3s). Local never
# calls this - values.local.yaml is used as-is, no external DB to render.
render-values:
	@command -v envsubst >/dev/null || { echo "envsubst not found (install gettext-base)"; exit 1; }
	@test -f .env || { echo ".env not found - copy .env.example to .env and fill it in first"; exit 1; }
	@set -a; . ./.env; set +a; \
	if [ -z "$$PG_HOST" ]; then PG_HOST=$$(hostname -I | awk '{print $$1}'); fi; \
	export PG_HOST PG_PORT PG_DB_NAME PG_USER PG_PASSWORD PG_TLS_ENABLED PG_TLS_DISABLE_HOST_VERIFICATION COOKIE_SECURE; \
	envsubst < values.template.yaml > values.rendered.yaml; \
	echo "Rendered values.rendered.yaml (PG_HOST=$$PG_HOST PG_DB_NAME=$$PG_DB_NAME)"

# local: values.local.yaml as-is (bundled Postgres pod, nothing to render).
# production: render .env's PG_* into values.rendered.yaml first. Either way
# the helm install below reads from values.rendered.yaml.
install:
	@if [ "$(DEPLOY_ENV)" = "local" ]; then \
		cp values.local.yaml values.rendered.yaml; \
	else \
		$(MAKE) render-values; \
	fi
	$(MAKE) create-namespace
	helm repo add airbyte https://airbytehq.github.io/charts --force-update
	helm repo update
	helm upgrade --install $(RELEASE_NAME) airbyte/airbyte --version $(CHART_VERSION) -n $(NAMESPACE) -f values.rendered.yaml --timeout $(HELM_TIMEOUT) \
		|| { \
			echo ""; \
			echo "======================================"; \
			echo " install failed - dumping diagnostics"; \
			echo "======================================"; \
			kubectl get jobs -n $(NAMESPACE); \
			echo ""; \
			kubectl get pods -n $(NAMESPACE); \
			echo ""; \
			echo "--- airbyte-bootloader events (ContainerCreating = image still pulling / mount failing) ---"; \
			kubectl describe pod airbyte-bootloader -n $(NAMESPACE) 2>&1 | sed -n '/^Events:/,$$p' || true; \
			echo ""; \
			echo "--- airbyte-bootloader logs (most common failure: can't reach Postgres) ---"; \
			kubectl logs -n $(NAMESPACE) pod/airbyte-bootloader --tail=200 2>&1 || true; \
			exit 1; \
		}
	$(MAKE) fixup-minio
	$(MAKE) expose-server

upgrade: install

# The chart's airbyte-minio StatefulSet is annotated helm.sh/hook: pre-install
# ONLY (no pre-upgrade) - patch it by hand every time so a values change (or
# a fresh cluster where it's already right) always takes effect.
fixup-minio:
	@CURRENT_IMAGE=$$(kubectl get statefulset airbyte-minio -n $(NAMESPACE) -o jsonpath='{.spec.template.spec.containers[0].image}' 2>/dev/null); \
	if [ "$$CURRENT_IMAGE" != "$(MINIO_IMAGE)" ]; then \
		echo "Patching airbyte-minio StatefulSet image ($$CURRENT_IMAGE -> $(MINIO_IMAGE))"; \
		kubectl set image statefulset/airbyte-minio airbyte-minio=$(MINIO_IMAGE) -n $(NAMESPACE); \
		kubectl delete pod airbyte-minio-0 -n $(NAMESPACE) --ignore-not-found; \
	else \
		echo "airbyte-minio already on the correct image, nothing to patch"; \
	fi

uninstall:
	helm uninstall $(RELEASE_NAME) -n $(NAMESPACE) || true
	kubectl delete namespace $(NAMESPACE) --ignore-not-found=true

# Chart 2.2.0 has webapp.enabled=false by default - the UI is served
# directly from airbyte-server:8001. This NodePort Service is a
# hand-maintained resource (outside the helm release) giving a stable
# <host-ip>:30800 endpoint, instead of a 127.0.0.1-only port-forward.
expose-server:
	kubectl apply -f expose-server.yaml

credentials:
	@echo "password:      $$(kubectl get secret airbyte-auth-secrets -n $(NAMESPACE) -o jsonpath='{.data.instance-admin-password}' | base64 -d)"
	@echo "client-id:     $$(kubectl get secret airbyte-auth-secrets -n $(NAMESPACE) -o jsonpath='{.data.instance-admin-client-id}' | base64 -d)"
	@echo "client-secret: $$(kubectl get secret airbyte-auth-secrets -n $(NAMESPACE) -o jsonpath='{.data.instance-admin-client-secret}' | base64 -d)"

status:
	kubectl get pods -n $(NAMESPACE)

version:
	@echo "--- Helm release (chart / app version) ---"
	helm list -n $(NAMESPACE) -f "^$(RELEASE_NAME)$$"
	@echo ""
	@echo "--- Image tags actually running ---"
	kubectl get pods -n $(NAMESPACE) -o jsonpath='{range .items[*]}{.metadata.labels.app\.kubernetes\.io/name}{"\t"}{.spec.containers[0].image}{"\n"}{end}' | sort -u

logs-server:
	kubectl logs -n $(NAMESPACE) deployment/airbyte-server -f

logs-worker:
	kubectl logs -n $(NAMESPACE) deployment/airbyte-worker -f

logs-temporal:
	kubectl logs -n $(NAMESPACE) deployment/airbyte-temporal -f

logs-bootloader:
	kubectl logs -n $(NAMESPACE) pod/airbyte-bootloader --tail=200

# DEPLOY_ENV=local only: logs for the chart's bundled Postgres pod.
logs-postgresql:
	kubectl logs -n $(NAMESPACE) statefulset/airbyte-db -f

port-forward:
	kubectl port-forward deployment/airbyte-server $(PORT):8001 -n $(NAMESPACE)

services:
	kubectl get svc -n $(NAMESPACE)

deployments:
	kubectl get deployments -n $(NAMESPACE)

all:
	kubectl get all -n $(NAMESPACE)

describe:
	kubectl describe pods -n $(NAMESPACE)

events:
	kubectl get events -n $(NAMESPACE) --sort-by=.metadata.creationTimestamp

start: install-deps install-k3s wait-cluster install status
