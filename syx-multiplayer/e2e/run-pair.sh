#!/usr/bin/env bash
# Two-instance end-to-end test: host (real data dir) + joiner (.mp-test-home).
# Logs go to $LOGDIR (default: ./logs). Extra args are passed to BOTH JVMs
# (e.g. -Dsyxmp.rndtrace=1). Windows are placed side by side (windowed mode).
set -u
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJ="$(cd "$HERE/../.." && pwd)"
LOGDIR="${LOGDIR:-$HERE/logs}"; mkdir -p "$LOGDIR"
"$HERE/kill-games.sh"; sleep 2; rm -f "$LOGDIR/host.log" "$LOGDIR/joiner.log"
# Data dirs: host = the real one, joiner = under .mp-test-home (see run-instance.sh).
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) # Windows: the host is isolated too (the real profile may have other mods enabled)
    export SYX_HOST_DATA_HOME="${SYX_HOST_DATA_HOME:-$PROJ/.mp-test-home-host}"
    HOSTDATA="$SYX_HOST_DATA_HOME/songsofsyx"; JOINDATA="$PROJ/.mp-test-home/songsofsyx"; SETSID="" ;;
  *) HOSTDATA="$HOME/.local/share/songsofsyx"; JOINDATA="$PROJ/.mp-test-home/.local/share/songsofsyx"; SETSID="setsid" ;;
esac
rm -f "$HOSTDATA/logs/syxmp-rnd.txt" "$JOINDATA/logs/syxmp-rnd.txt"
SYX_DATA_HOME="${SYX_HOST_DATA_HOME:-}" nohup $SETSID "$HERE/run-instance.sh" "$LOGDIR/host.log" 0 0 -Dsyxmp.autoload=1 -Dsyxmp.autohost=1 -Dsyxmp.autounpause=1 "$@" >/dev/null 2>&1 &
# JOINER_MODE=menu joins straight from the main menu (tests the menu join flow);
# default loads its own save first and joins from in-game.
if [ "${JOINER_MODE:-game}" = "ui" ]; then
  # Joins by clicking through the real menu (dev.UiRobot): entry, fields, typing, join button.
  JOINER_ARGS="-Dsyxmp.uijoin=127.0.0.1:30599"; JOINER_DELAY=60
elif [ "${JOINER_MODE:-game}" = "menu" ]; then
  JOINER_ARGS="-Dsyxmp.autojoinmenu=127.0.0.1:30599"; JOINER_DELAY=75
else
  JOINER_ARGS="-Dsyxmp.autoload=1 -Dsyxmp.autojoin=127.0.0.1:30599"; JOINER_DELAY=40
fi
SYX_DATA_HOME="$PROJ/.mp-test-home" nohup $SETSID "$HERE/run-instance.sh" "$LOGDIR/joiner.log" 1920 $JOINER_DELAY $JOINER_ARGS "$@" ${JOINER_EXTRA:-} >/dev/null 2>&1 &
echo "launched; logs in $LOGDIR"
