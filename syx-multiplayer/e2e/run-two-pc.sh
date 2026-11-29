#!/usr/bin/env bash
# One two-PC run: host here, joiner on the node via its job poller (node-agent.sh), then the summary.
# usage: [FRESH=1] run-two-pc.sh <label> <watch seconds> [JVM flags for BOTH sides...]
# Needs the relay (tools/xfer/Xfer.java) running and a packaged build in dist/ (package.sh).
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; DIST="$HERE/../dist"
LABEL="$1"; WATCH="$2"; shift 2
ZIP="SyxMultiplayer-$(cat "$HERE/../out/VERSION").zip"
[ -f "$DIST/$ZIP" ] || { echo "no $ZIP in dist (run package.sh)"; exit 1; }
cp "$HERE/node-run.sh" "$HERE/node-agent.sh" "$DIST/"
# Nothing for the node to do until the host is up (it runs whatever job.txt holds when the relay appears).
printf '%s
%s
' "idle-$(date +%s)" "true" > "$DIST/job.txt"
# The relay only lives for the duration of this run.
XFER="$HERE/../../tools/xfer"; RELAY_IP="${RELAY_IP:-192.168.1.238}"
if ! curl -s -m 2 -o /dev/null "http://$RELAY_IP:8766/dl/node-run.sh"; then
  ( cd "$XFER" && nohup ../jdk21/bin/java.exe Xfer.java "$RELAY_IP" "$(cygpath -m "$XFER/inbox")" "$(cygpath -m "$DIST")" > "$XFER/relay.log" 2>&1 & echo $! > "$XFER/relay.pid" )
  for i in $(seq 1 20); do sleep 1; curl -s -m 2 -o /dev/null "http://$RELAY_IP:8766/dl/node-run.sh" && break; done
  STARTED_RELAY=1
fi
stop_relay() { [ "${STARTED_RELAY:-0}" = 1 ] && powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { \$_.CommandLine -like '*Xfer.java*' } | ForEach-Object { Stop-Process -Id \$_.ProcessId -Force }" >/dev/null 2>&1; }
trap stop_relay EXIT
rm -f "$XFER/inbox/$LABEL-out.txt"
"$HERE/run-host.sh" "$@" || exit 1
# (each JVM flag is quoted for the node's shell: values may hold spaces and ";", e.g. -Dsyxmp.autoraid)
printf '%s\n%s\n' "$LABEL-$(date +%s)" "FRESH=${FRESH:-0} JOINPROP=${JOINPROP:-syxmp.autojoinmenu} bash node-run.sh $LABEL $ZIP $WATCH $(printf "%q " "$@")" > "$DIST/job.txt"
"$HERE/wait-run.sh" "$LABEL" $((WATCH + 420))
