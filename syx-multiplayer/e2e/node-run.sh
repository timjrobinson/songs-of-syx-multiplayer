#!/usr/bin/env bash
# Second-PC joiner run for two-PC tests (Windows, Git Bash). Fetches a mod build from the host's
# file relay, installs it into an isolated data home, joins the host, waits for a desync or a
# time limit, then uploads the logs back to the relay.
#
# usage: node-run.sh <label> <zip name on relay> <watch seconds> [extra JVM args...]
# env:   RELAY (default http://192.168.1.238:8766)  HOSTADDR (default 192.168.1.238:30599)
#        FRESH=1  start from a brand-new data home (no cache, no profile): a first-ever run
#        ROOT (default /c/SyxMP-test)  GAME (default: Steam's default library)
set -u
LABEL="$1"; ZIP="$2"; WATCH="$3"; shift 3
RELAY="${RELAY:-http://192.168.1.238:8766}"; HOSTADDR="${HOSTADDR:-192.168.1.238:30599}"
ROOT="${ROOT:-/c/SyxMP-test}"; GAME="${GAME:-/c/Program Files (x86)/Steam/steamapps/common/Songs of Syx}"
HOME_DIR="$ROOT/joiner-home"; DATA="$HOME_DIR/songsofsyx"; LOG="$ROOT/joiner.log"
mkdir -p "$ROOT"; exec > >(tee "$ROOT/$LABEL.out") 2>&1
kill_game() { powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { \$_.CommandLine -like '*init.MainProcess*' } | ForEach-Object { Stop-Process -Id \$_.ProcessId -Force }" >/dev/null 2>&1; sleep 2; }
up() { [ -f "$1" ] && echo "upload $2: $(curl -s -T "$1" "$RELAY/up/$LABEL-$2")" || echo "upload $2: (missing)"; }

kill_game
mkdir -p "$ROOT/dl" && curl -s -f -o "$ROOT/dl/$ZIP" "$RELAY/dl/$ZIP" || { echo "FAILED to download $ZIP"; exit 1; }
rm -rf "$ROOT/dl/SyxMultiplayer" && unzip -oq "$ROOT/dl/$ZIP" -d "$ROOT/dl" || { echo "FAILED to unzip"; exit 1; }
if [ "${FRESH:-0}" = "1" ] && [ -d "$HOME_DIR" ]; then
  OLD="$ROOT/joiner-home.old-$(date +%s)"; mv "$HOME_DIR" "$OLD"
  mkdir -p "$DATA/saves/saves" "$DATA/saves/profile" "$DATA/settings" "$DATA/logs" "$DATA/mods"
  cp "$OLD/songsofsyx/settings/LauncherSettings.txt" "$DATA/settings/"
  cp "$OLD"/songsofsyx/saves/saves/Elote-*.save "$DATA/saves/saves/"
  echo "fresh data home (old one kept at $OLD)"
fi
mkdir -p "$DATA/mods" "$DATA/logs" && rm -rf "$DATA/mods/SyxMultiplayer" && cp -r "$ROOT/dl/SyxMultiplayer" "$DATA/mods/"
echo "mod: $(grep VERSION "$DATA/mods/SyxMultiplayer/_Info.txt")"
mkdir -p "$ROOT/logs-old" && mv "$DATA"/logs/syxmp* "$ROOT/logs-old/" 2>/dev/null

touch "$LOG.start"
MOD="$(cygpath -m "$DATA")/mods/SyxMultiplayer/V71/script/SyxMultiplayer.jar"
( cd "$GAME" && export APPDATA="$(cygpath -w "$HOME_DIR")" && MSYS_NO_PATHCONV=1 ./jre/bin/java.exe "-javaagent:$MOD" -Xms512m -Xmx4096m -Dfile.encoding=UTF-8 \
    "-D${JOINPROP:-syxmp.autojoinmenu}=$HOSTADDR" "$@" -cp "$MOD;base/script/000_Tutorial.jar;base/script/001_Tutorial.jar;SongsOfSyx.jar" init.MainProcess > "$LOG" 2>&1 ) &
t0=$(date +%s); ready=0; why="time limit"
while true; do
  sleep 5; now=$(date +%s)
  if [ $ready = 0 ]; then
    grep -aq "world ready" "$LOG" 2>/dev/null && { ready=$now; echo "world ready after $((now-t0))s"; }
    [ $ready = 0 ] && [ $((now-t0)) -gt 300 ] && { why="never joined"; break; }
  fi
  grep -aq "DESYNC" "$LOG" 2>/dev/null && { why="desync"; sleep 40; break; }
  grep -aq "ERROR IN UPDATER" "$LOG" 2>/dev/null && { why="CRASH"; sleep 5; break; }
  grep -aq "connection lost" "$LOG" 2>/dev/null && ! grep -aq "resync" "$LOG" && { why="connection lost"; sleep 5; break; }
  tasklist 2>/dev/null | grep -qi "java.exe" || { why="game exited"; break; }
  [ $ready != 0 ] && [ $((now-ready)) -ge "$WATCH" ] && break
done
kill_game
echo "RESULT: $why"
echo "desync lines: $(grep -ac DESYNC "$LOG")  state ok: $(grep -ac 'state check ok' "$LOG")  state mismatch: $(grep -ac 'STATE MISMATCH' "$LOG")"
grep -a "DESYNC\|STATE MISMATCH\|Exception" "$LOG" | cut -c1-260 | head -12
echo "last clock: $(grep -a 'clock:' "$LOG" | tail -1 | cut -c1-100)"
up "$LOG" joiner.log; up "$DATA/logs/syxmp.log" syxmp.log
up "$DATA/logs/syxmp-monkey.txt" monkey.txt
for f in "$GAME"/errorLogs/*; do [ -f "$f" ] && [ "$f" -nt "$LOG.start" ] && up "$f" "crash-$(basename "$f" | tr -c 'A-Za-z0-9._
-' _)"; done
grep -a "UNSYNCED" "$LOG" | sed 's/^[^U]*UNSYNCED/UNSYNCED/' | sort | uniq -c | sort -rn | head -20
for f in "$DATA"/logs/syxmp-desync-*.txt; do [ -f "$f" ] && up "$f" desync-report.txt; done
up "$DATA/logs/syxmp-rnd-desync.txt" rnd-desync.txt
[ "$why" = "desync" ] && up "$DATA/logs/syxmp-rnd.txt" rnd.txt
for f in "$DATA"/logs/syxmp-dump-*.bin; do [ -f "$f" ] && up "$f" "$(basename "$f")"; done
echo "DONE"
sleep 1; curl -s -T "$ROOT/$LABEL.out" "$RELAY/up/$LABEL-out.txt" >/dev/null
exit 0
