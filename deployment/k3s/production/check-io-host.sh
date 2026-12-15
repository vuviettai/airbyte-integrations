#!/usr/bin/env bash
#
# Quick disk-I/O health check for the Ubuntu host running k3s/Airbyte.
# Written for the symptom seen on live-ioc-th: load average >> nproc while
# %CPU stayed mostly idle - a classic sign of I/O wait (processes stuck in
# uninterruptible sleep on disk), which was tight enough to make k8s kill
# JVM-heavy pods mid-startup (see values-host.yaml's probe timing comments)
# and make the crash loop worse (cold JVM starts add more I/O pressure).
#
# Usage:
#   ./check-io-host.sh          # one-shot snapshot
#   ./check-io-host.sh watch    # refresh every 5s until Ctrl+C

set -uo pipefail

SAMPLE_SECS=2
IOWAIT_WARN=20   # % - above this, disk is a real bottleneck
UTIL_WARN=80     # % - per-device saturation

hr() { printf '%s\n' "----------------------------------------"; }

section_load() {
  hr; echo "LOAD vs CPU COUNT"; hr
  local nproc_n load1
  nproc_n=$(nproc)
  load1=$(cut -d' ' -f1 /proc/loadavg)
  echo "nproc: $nproc_n   load(1m): $load1"
  # bc may not be installed; compare with awk instead
  awk -v l="$load1" -v n="$nproc_n" 'BEGIN {
    if (l > n) printf "  -> load exceeds CPU count (%.1fx) - check iowait below, not just CPU%%\n", l/n;
    else print "  -> load is within CPU count, unlikely to be I/O-bound right now";
  }'
}

section_iowait() {
  hr; echo "CPU / IOWAIT (avg over ${SAMPLE_SECS}s)"; hr
  if command -v iostat >/dev/null 2>&1; then
    # -c: CPU report only; last of two samples = current rate, not since boot
    iostat -c "$SAMPLE_SECS" 2 | awk -v warn="$IOWAIT_WARN" '
      /^avg-cpu/ { header=$0; getline; iowait=$4;
        print header;
        print;
        if (iowait+0 > warn) print "  -> %iowait is high (" iowait "% > " warn "%) - disk is likely the bottleneck";
        found=1
      }
      END { if (!found) print "(unexpected iostat output)" }
    ' | tail -4
  else
    echo "iostat not found (package: sysstat). Falling back to vmstat."
    vmstat "$SAMPLE_SECS" 2 | tail -1 | awk -v warn="$IOWAIT_WARN" '{
      print "r="$1" b="$2" (blocked-on-io procs)  wa="$16"%";
      if ($16+0 > warn) print "  -> wa (iowait) is high (" $16 "% > " warn "%) - disk is likely the bottleneck";
    }'
    echo "For per-device stats, install sysstat: sudo apt-get install -y sysstat"
  fi
}

section_per_device() {
  hr; echo "PER-DEVICE UTILIZATION"; hr
  if command -v iostat >/dev/null 2>&1; then
    iostat -xz "$SAMPLE_SECS" 2 | awk -v warn="$UTIL_WARN" '
      BEGIN { block=0 }
      /^Device/ { block++; if (block==2) print; next }
      block==2 && NF>0 { print;
        util=$NF;
        if (util+0 > warn) print "  -> " $1 " is saturated (%util=" util "% > " warn "%)";
      }
    '
  else
    echo "iostat not found (package: sysstat) - skipping. Install with:"
    echo "  sudo apt-get install -y sysstat"
  fi
}

section_top_io_procs() {
  hr; echo "TOP I/O-CONSUMING PROCESSES (over ${SAMPLE_SECS}s)"; hr
  if command -v pidstat >/dev/null 2>&1; then
    # UID/PID columns must be pure numbers - pidstat repeats the column
    # header (starting with a HH:MM:SS timestamp, so a naive "$1 ~ /^[0-9]/"
    # check wrongly matches it) once per sample, and adds an "Average:" line.
    echo "TIME         UID       PID   kB_rd/s   kB_wr/s kB_ccwr/s iodelay  Command"
    pidstat -d "$SAMPLE_SECS" 1 2>/dev/null \
      | awk 'NF>=8 && $2 ~ /^[0-9]+$/ && $3 ~ /^[0-9]+$/ {print ($4+$5) "\t" $0}' \
      | sort -rn | cut -f2- | head -10
  elif command -v iotop >/dev/null 2>&1; then
    sudo iotop -b -n 1 -o | head -15
  else
    echo "Neither pidstat nor iotop found. Doing a manual /proc snapshot instead"
    echo "(sudo apt-get install -y sysstat   gives pidstat, the more accurate option)"
    echo ""
    declare -A before after
    for pid_dir in /proc/[0-9]*; do
      pid=${pid_dir#/proc/}
      io_file="$pid_dir/io"
      [ -r "$io_file" ] || continue
      bytes=$(awk '/^(read|write)_bytes:/ {sum+=$2} END {print sum+0}' "$io_file" 2>/dev/null)
      before[$pid]=$bytes
    done
    sleep "$SAMPLE_SECS"
    {
      printf '%-8s %-12s %s\n' "PID" "BYTES/s" "CMD"
      for pid in "${!before[@]}"; do
        io_file="/proc/$pid/io"
        [ -r "$io_file" ] || continue
        b=$(awk '/^(read|write)_bytes:/ {sum+=$2} END {print sum+0}' "$io_file" 2>/dev/null)
        delta=$(( (b - ${before[$pid]}) / SAMPLE_SECS ))
        [ "$delta" -gt 0 ] || continue
        cmd=$(tr '\0' ' ' < "/proc/$pid/cmdline" 2>/dev/null | cut -c1-60)
        printf '%-8s %-12s %s\n' "$pid" "$delta" "${cmd:-<unknown>}"
      done | sort -k2 -rn | head -10
    }
  fi
}

section_disk_space() {
  hr; echo "DISK SPACE (full disks make I/O worse, not just slow)"; hr
  df -hT --exclude-type=tmpfs --exclude-type=devtmpfs | awk 'NR==1 || $6+0 >= 80 {print} NR==1{next}'
  df -hT --exclude-type=tmpfs --exclude-type=devtmpfs
}

run_once() {
  section_load
  section_iowait
  section_per_device
  section_top_io_procs
  section_disk_space
}

if [ "${1:-}" = "watch" ]; then
  while true; do
    clear
    date
    run_once
    sleep 5
  done
else
  run_once
fi
