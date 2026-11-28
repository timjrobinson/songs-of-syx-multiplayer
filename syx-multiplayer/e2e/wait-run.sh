#!/usr/bin/env bash
# Wait until the node's runner has uploaded <label>-out.txt to the relay inbox (or timeout), then print it
# with the host-side summary. usage: wait-run.sh <label> [timeout seconds, default 540]
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; IN="$HERE/../../tools/xfer/inbox"; L="$1"; T="${2:-540}"
t0=$(date +%s)
until [ -f "$IN/$L-out.txt" ] || [ $(( $(date +%s) - t0 )) -ge "$T" ]; do sleep 5; done
if [ -f "$IN/$L-out.txt" ]; then echo "--- node:"; cat "$IN/$L-out.txt"; else echo "--- node: still running after ${T}s"; fi
H="$HERE/logs/host.log"
echo "--- host: $(grep -a 'clock:' "$H" | tail -1 | cut -c14-90) joins=$(grep -ac 'player joining' "$H") desync=$(grep -ac 'desynced at' "$H") exceptions=$(grep -ac 'Exception' "$H") actions=$(grep -ac 'auto\] ' "$H")"
grep -a 'Exception\|desynced\|UNSYNCED' "$H" | cut -c1-220 | sort | uniq -c | head -8
