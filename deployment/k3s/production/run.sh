#!/usr/bin/env bash

set -e

CLUSTER_NAME="airbyte"
NAMESPACE="airbyte"
PORT=8000
RELEASE_NAME="airbyte"

create_cluster() {
    k3d cluster create "$CLUSTER_NAME" 
    --agents 2 
    --port "$PORT:80@loadbalancer"
}

delete_cluster() {
    k3d cluster delete "$CLUSTER_NAME"
}

create_namespace() {
    kubectl create namespace "$NAMESPACE" || true
}

install_airbyte() {
    helm repo add airbyte https://airbytehq.github.io/helm-charts || true
    helm repo update

    helm install "$RELEASE_NAME" airbyte/airbyte 
    -n "$NAMESPACE" 
    -f values.yaml
}

upgrade_airbyte() {
    helm upgrade "$RELEASE_NAME" airbyte/airbyte 
    -n "$NAMESPACE" 
    -f values.yaml
}

uninstall_airbyte() {
    helm uninstall "$RELEASE_NAME" -n "$NAMESPACE"
}

status() {
    kubectl get pods -n "$NAMESPACE"
}

logs_server() {
    kubectl logs -n "$NAMESPACE" deployment/airbyte-server -f
}

logs_worker() {
    kubectl logs -n "$NAMESPACE" deployment/airbyte-worker -f
}

port_forward() {
    kubectl port-forward svc/airbyte-webapp "$PORT":80 -n "$NAMESPACE"
}

start_all() {
    create_cluster
    create_namespace
    install_airbyte
    status
}

help() {
    echo ""
    echo "Usage:"
    echo "./run.sh COMMAND"
    echo ""
    echo "Commands:"
    echo "create-cluster"
    echo "delete-cluster"
    echo "create-namespace"
    echo "install-airbyte"
    echo "upgrade-airbyte"
    echo "uninstall-airbyte"
    echo "start-all"
    echo "status"
    echo "logs-server"
    echo "logs-worker"
    echo "port-forward"
    echo ""
}

case "$1" in
    create-cluster) create_cluster ;;
    delete-cluster) delete_cluster ;;
    create-namespace) create_namespace ;;
    install-airbyte) install_airbyte ;;
    upgrade-airbyte) upgrade_airbyte ;;
    uninstall-airbyte) uninstall_airbyte ;;
    start-all) start_all ;;
    status) status ;;
    logs-server) logs_server ;;
    logs-worker) logs_worker ;;
    port-forward) port_forward ;;
    *) help ;;
esac
