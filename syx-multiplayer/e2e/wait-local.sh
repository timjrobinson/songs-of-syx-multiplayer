#!/usr/bin/env bash
# Wait N seconds after the local joiner is in lockstep, then summarize both logs. usage: wait-local.sh <seconds>
cd "$(dirname "${BASH_SOURCE[0]}")/logs" || exit 1
t0=$(date +%s); until grep -aq "world ready" joiner.log 2>/dev/null || [ $(( $(date +%s) - t0 )) -gt 300 ]; do sleep 3; done
t1=$(date +%s); until [ $(( $(date +%s) - t1 )) -ge "$1" ] || grep -aq "DESYNC" joiner.log; do sleep 5; done
for f in host joiner; do echo "$f: $(grep -a 'clock:' $f.log | tail -1 | cut -c14-90) desync=$(grep -ac 'DESYNC' $f.log) ok=$(grep -ac 'state check ok' $f.log) mismatch=$(grep -ac 'STATE MISMATCH' $f.log) exc=$(grep -ac 'Exception' $f.log)"; done
grep -a 'DESYNC\|STATE MISMATCH\|Exception' host.log joiner.log | cut -c1-230 | sort | uniq -c | head -8
