#!/usr/bin/env bash
# Host side of a two-PC test: start one hosting instance (isolated data home on Windows) and
# return once it listens. Extra args go to the JVM. Log: e2e/logs/host.log
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; PROJ="$(cd "$HERE/../.." && pwd)"
"$HERE/kill-games.sh" >/dev/null; mkdir -p "$HERE/logs"; rm -f "$HERE/logs/host.log"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) export SYX_DATA_HOME="${SYX_HOST_DATA_HOME:-$PROJ/.mp-test-home-host}" ;; esac
nohup "$HERE/run-instance.sh" "$HERE/logs/host.log" 0 0 -Dsyxmp.autoload=1 -Dsyxmp.autohost=1 -Dsyxmp.autounpause=1 "$@" >/dev/null 2>&1 &
for i in $(seq 1 60); do sleep 3; grep -aq "listening on tcp port\|hosting on port" "$HERE/logs/host.log" 2>/dev/null && { echo "host listening"; exit 0; }; done
echo "host did not start listening"; exit 1
