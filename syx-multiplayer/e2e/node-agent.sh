#!/usr/bin/env bash
# Second-PC job poller for two-PC tests. Polls the host's relay for dist/job.txt:
#   line 1: job id (any new value starts the job)   line 2: a shell command line, run in $ROOT
# Each job first re-downloads node-run.sh. Started once on the node; stop it by posting the job "quit".
RELAY="${RELAY:-http://192.168.1.238:8766}"; ROOT="${ROOT:-/c/SyxMP-test}"; cd "$ROOT" || exit 1
last="$(cat "$ROOT/agent.last" 2>/dev/null)"
echo "agent started $(date)" >> "$ROOT/agent.log"
while true; do
  job="$(curl -s -f -m 5 "$RELAY/dl/job.txt" | tr -d '\r')"
  id="$(printf '%s\n' "$job" | sed -n 1p)"; cmd="$(printf '%s\n' "$job" | sed -n 2p)"
  if [ -n "$id" ] && [ "$id" != "$last" ]; then
    last="$id"; echo "$id" > "$ROOT/agent.last"
    [ "$cmd" = "quit" ] && { echo "agent quit $(date)" >> "$ROOT/agent.log"; exit 0; }
    echo "job $id: $cmd" >> "$ROOT/agent.log"
    curl -s -f -o "$ROOT/node-run.sh" "$RELAY/dl/node-run.sh"
    bash -c "$cmd" >> "$ROOT/agent.log" 2>&1
    echo "job $id finished rc=$? $(date)" >> "$ROOT/agent.log"
  fi
  sleep 5
done
