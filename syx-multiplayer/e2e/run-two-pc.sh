#!/usr/bin/env bash
# One two-PC run: host here, joiner on the node via its job poller (node-agent.sh), then the summary.
# usage: [FRESH=1] run-two-pc.sh <label> <watch seconds> [JVM flags for BOTH sides...]
# Needs the relay (tools/xfer/Xfer.java) running and a packaged build in dist/ (package.sh).
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"; DIST="$HERE/../dist"
LABEL="$1"; WATCH="$2"; shift 2
ZIP="SyxMultiplayer-$(cat "$HERE/../out/VERSION").zip"
[ -f "$DIST/$ZIP" ] || { echo "no $ZIP in dist (run package.sh)"; exit 1; }
cp "$HERE/node-run.sh" "$HERE/node-agent.sh" "$DIST/"
"$HERE/run-host.sh" "$@" || exit 1
printf '%s\n%s\n' "$LABEL-$(date +%s)" "FRESH=${FRESH:-0} bash node-run.sh $LABEL $ZIP $WATCH $*" > "$DIST/job.txt"
"$HERE/wait-run.sh" "$LABEL" $((WATCH + 420))
