#!/usr/bin/env bash
#
# Installs k3s directly on this Linux host (no Docker, no kind/k3d node
# container) and wires up a kubeconfig for kubectl/helm.
#
# Usage:
#   sudo ./install-k3s.sh              # install + configure kubeconfig
#   sudo ./install-k3s.sh uninstall    # remove k3s from this host
#   ./install-k3s.sh host-ip           # print the IP pods will need to reach this host

set -euo pipefail

# Under `sudo`, $HOME is root's home (sudo's default env_reset), not the
# invoking user's - resolve the real target home so kubeconfig lands where
# Makefile.host's non-sudo `kubectl`/`helm` calls (KUBECONFIG=$HOME/.kube/config
# as that same user) will actually find it.
if [ -n "${SUDO_USER:-}" ]; then
  TARGET_HOME="$(getent passwd "$SUDO_USER" | cut -d: -f6)"
else
  TARGET_HOME="$HOME"
fi
KUBECONFIG_DEST="${KUBECONFIG_DEST:-$TARGET_HOME/.kube/config}"
# We run our own api-egress (nginx) gateway and expose the UI via
# port-forward, so the bundled ingress controller and LB aren't needed.
DISABLE_COMPONENTS="traefik,servicelb"

require_root() {
  if [ "$(id -u)" -ne 0 ]; then
    echo "Re-run with sudo: this installs a systemd service and writes to /etc" >&2
    exit 1
  fi
}

install_k3s() {
  require_root

  if systemctl is-active --quiet k3s 2>/dev/null; then
    echo "k3s already installed and running, skipping install"
    return
  fi

  echo "======================================"
  echo " Installing k3s directly on host"
  echo "======================================"

  curl -sfL https://get.k3s.io | \
    INSTALL_K3S_EXEC="server --disable=${DISABLE_COMPONENTS} --write-kubeconfig-mode=644" \
    sh -

  echo "Waiting for node to be Ready..."
  until k3s kubectl get nodes 2>/dev/null | grep -q " Ready"; do
    echo "  ... node not Ready yet, retrying in 2s"
    sleep 2
  done
  k3s kubectl get nodes
}

setup_kubeconfig() {
  echo "======================================"
  echo " Writing kubeconfig to $KUBECONFIG_DEST"
  echo "======================================"

  mkdir -p "$(dirname "$KUBECONFIG_DEST")"
  cp /etc/rancher/k3s/k3s.yaml "$KUBECONFIG_DEST"
  chmod 600 "$KUBECONFIG_DEST"

  if [ -n "${SUDO_USER:-}" ]; then
    chown -R "$SUDO_USER" "$(dirname "$KUBECONFIG_DEST")"
  fi

  echo "Done. export KUBECONFIG=$KUBECONFIG_DEST"
}

print_host_ip() {
  HOST_IP=$(hostname -I 2>/dev/null | awk '{print $1}')

  echo "======================================"
  echo " Host IP for external services (Postgres, etc.)"
  echo "======================================"
  echo "$HOST_IP"
  echo ""
  echo "Pods run in k3s's own pod network (flannel), not the host's network"
  echo "namespace, so 'localhost'/127.0.0.1 inside the cluster is NOT this"
  echo "machine. Point values-host.yaml's DB host at this IP and make sure"
  echo "Postgres is listening on it (not only 127.0.0.1)."
}

uninstall_k3s() {
  require_root
  if [ -x /usr/local/bin/k3s-uninstall.sh ]; then
    /usr/local/bin/k3s-uninstall.sh
  else
    echo "k3s-uninstall.sh not found, k3s may not be installed"
  fi
}

case "${1:-}" in
  uninstall)  uninstall_k3s ;;
  kubeconfig) setup_kubeconfig ;;
  host-ip)    print_host_ip ;;
  "")
    install_k3s
    setup_kubeconfig
    print_host_ip
    ;;
  *)
    echo "Usage: $0 [uninstall|kubeconfig|host-ip]" >&2
    exit 1
    ;;
esac
