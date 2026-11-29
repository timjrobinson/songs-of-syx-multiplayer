#!/usr/bin/env bash
# One clicking instance (host) + one idle joiner, a state check every few seconds, no resync:
# stops at the first mismatch and prints what the host did (clicks, synced commands, warnings)
# between the last good check and the bad one. usage: monkey-bisect.sh <seed> [max seconds] [speed]
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; SEED="$1"; MAX="${2:-300}"; SPEED="${3:-5}"
JOINER_MODE=menu JOINER_EXTRA="-Dsyxmp.monkey.off=1" "$HERE/run-pair.sh" -Dsyxmp.autospeed=$SPEED -Dsyxmp.statecheck.minutes=0.08 \
  -Dsyxmp.noresync=1 -Dsyxmp.monkey=$SEED -Dsyxmp.monkey.rate=20 -Dsyxmp.monkey.hostonly=1 $EXTRA >/dev/null 2>&1
cd "$HERE/logs" || exit 1
t0=$(date +%s); until grep -aq "world ready" joiner.log 2>/dev/null || [ $(( $(date +%s) - t0 )) -gt 240 ]; do sleep 3; done
t1=$(date +%s); until [ $(( $(date +%s) - t1 )) -ge "$MAX" ] || grep -a "STATE MISMATCH\|DESYNC:" joiner.log | grep -avq ": MESSAGES$"; do sleep 3; done
sleep 2
echo "seed $SEED: ok=$(grep -ac 'state check ok' joiner.log) messages-only=$(grep -ac ': MESSAGES$' joiner.log) $(grep -a 'STATE MISMATCH\|DESYNC:' joiner.log | grep -av ': MESSAGES$' | head -1 | cut -c14-170)"
bad=$(grep -a 'STATE MISMATCH' joiner.log | grep -av ': MESSAGES$' | head -1 | sed -E 's/.*window ([0-9]+).*/\1/')
[ -z "$bad" ] && exit 0
# host actions in the ~10 s of Timer before the bad window (600 units), by the t<timer> in robot lines
grep -a 'robot\] #\|auto-synced\|synced \|UNSYNCED\|refused\|state hashed\|speed set' host.log | awk -v b="$bad" '
  /state hashed at t/ { match($0,/t[0-9]+/); last=substr($0,RSTART+1,RLENGTH-1)+0; if (last<=b+40) { delete buf; n=0 } }
  { buf[n++]=$0 } END { for(i=0;i<n && i<60;i++) print substr(buf[i],1,210) }'
