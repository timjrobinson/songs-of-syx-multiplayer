#!/usr/bin/env bash
# Regression sweep: monkey-bisect over several seeds, one summary line each; stops at the first
# seed that is not clean (its logs, dumps and RNG traces are then still in place for diagnosis).
# usage: monkey-suite.sh "<seed> <seed>..." [seconds per seed] [speed]      (EXTRA = JVM flags)
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; SECS="${2:-300}"; SPEED="${3:-25}"
for s in $1; do
  out=$("$HERE/monkey-bisect.sh" "$s" "$SECS" "$SPEED" 2>&1 | head -1)
  echo "$out"
  case "$out" in *MISMATCH*|*DESYNC*) echo "stopped at seed $s"; exit 1 ;; esac
done
echo "all clean"
