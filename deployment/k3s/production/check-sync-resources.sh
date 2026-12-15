#!/usr/bin/env bash
# Đo tài nguyên mà các sync job (replication pod) đang XIN (requests/limits)
# và đang DÙNG thật (kubectl top) — chạy trên host k3s trong lúc có sync đang
# chạy để biết nên đặt global.workloads.resources trong values-host.yaml bao
# nhiêu.
#
#   ./check-sync-resources.sh            # chụp 1 lần
#   watch -n 5 ./check-sync-resources.sh # theo dõi suốt 1 lần sync
#
# `kubectl top` cần metrics-server (k3s cài sẵn mặc định).

NAMESPACE=${NAMESPACE:-airbyte}

echo "=== Node: tổng tài nguyên và phần đã bị requests giữ chỗ ==="
kubectl describe nodes | grep -A8 "Allocated resources" | grep -E "cpu|memory"
kubectl top nodes 2>/dev/null

echo
echo "=== Pod sync/check/discover đang chạy: requests / limits từng container ==="
kubectl get pods -n "$NAMESPACE" --field-selector=status.phase!=Succeeded \
  -o custom-columns='POD:.metadata.name,CONTAINER:.spec.containers[*].name,CPU_REQ:.spec.containers[*].resources.requests.cpu,MEM_REQ:.spec.containers[*].resources.requests.memory,CPU_LIM:.spec.containers[*].resources.limits.cpu,MEM_LIM:.spec.containers[*].resources.limits.memory' \
  | grep -E "^POD|replication|check|discover|orchestrator"

echo
echo "=== Mức dùng THẬT của từng container (so với cột requests ở trên) ==="
kubectl top pods -n "$NAMESPACE" --containers 2>/dev/null \
  | grep -E "^POD|replication|check|discover|orchestrator" \
  || echo "(chưa có số liệu — metrics-server cần ~1 phút sau khi pod khởi động)"

echo
echo "=== Pod sync bị Pending (thiếu CPU/RAM để xếp lịch) ==="
kubectl get pods -n "$NAMESPACE" --field-selector=status.phase=Pending -o name
kubectl get events -n "$NAMESPACE" --field-selector=reason=FailedScheduling \
  --sort-by=.lastTimestamp 2>/dev/null | tail -5
