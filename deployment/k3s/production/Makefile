CLUSTER_NAME=airbyte
NAMESPACE=airbyte
PORT=8000
RELEASE_NAME=airbyte

KUBECONFIG=~/.kube/config

.PHONY: help create-cluster delete-cluster wait-cluster create-namespace install upgrade uninstall status logs-server logs-worker port-forward start

help:
	@echo "Airbyte Local Environment"
	@echo ""
	@echo "make start             Start full environment"
	@echo "make create-cluster    Create kind cluster"
	@echo "make delete-cluster    Delete cluster"
	@echo "make create-namespace  Create namespace"
	@echo "make install           Install Airbyte"
	@echo "make upgrade           Upgrade Airbyte"
	@echo "make uninstall         Uninstall Airbyte"
	@echo "make status            Show pod status"
	@echo "make logs-server       Server logs"
	@echo "make logs-worker       Worker logs"
	@echo "make port-forward      Open Airbyte UI"

create-cluster:
	kind delete cluster --name $(CLUSTER_NAME) || true
	kind create cluster \
		--name $(CLUSTER_NAME) \
		--config kind-config.yaml

wait-cluster:
	@echo "Waiting for Kubernetes API..."
	until kubectl get nodes >/dev/null 2>&1; do sleep 2; done
	kubectl get nodes

delete-cluster:
	kind delete cluster --name $(CLUSTER_NAME) || true

create-namespace:
	kubectl create namespace $(NAMESPACE) --dry-run=client -o yaml | kubectl apply -f -

install:
	helm repo add airbyte https://airbytehq.github.io/charts || true
	helm repo update
	helm uninstall $(RELEASE_NAME) -n $(NAMESPACE) || true
	kubectl delete secret -n $(NAMESPACE) -l owner=helm,name=$(RELEASE_NAME) || true
	helm install $(RELEASE_NAME) airbyte/airbyte -n $(NAMESPACE) -f values.yaml

upgrade:
	helm upgrade $(RELEASE_NAME) airbyte/airbyte -n $(NAMESPACE) -f values.yaml

uninstall:
	helm uninstall $(RELEASE_NAME) -n $(NAMESPACE) || true
	kubectl delete namespace $(NAMESPACE) --ignore-not-found=true
	kind delete cluster --name $(CLUSTER_NAME) || true

status:
	kubectl get pods -n $(NAMESPACE)

logs-server:
	kubectl logs -n $(NAMESPACE) deployment/airbyte-server -f

logs-worker:
	kubectl logs -n $(NAMESPACE) deployment/airbyte-worker -f

logs-temporal:
	kubectl logs -n $(NAMESPACE) deployment/airbyte-temporal -f

port-forward:
	kubectl port-forward svc/airbyte-webapp $(PORT):80 -n $(NAMESPACE)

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

start: create-cluster wait-cluster create-namespace install status