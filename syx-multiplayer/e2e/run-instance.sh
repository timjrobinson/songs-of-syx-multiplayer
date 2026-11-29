#!/usr/bin/env bash
# Launch a Songs of Syx instance with the MP mod + agent, bypassing the launcher.
# usage: run-instance.sh <logfile> <window-x> <delay-seconds> [extra jvm args...]
# Env: SYX_DATA_HOME = alternate data home for this instance (the joiner).
#   Linux/macOS: passed as -Duser.home; Windows: exported as APPDATA (the game
#   reads %AppData%\songsofsyx there, init/paths/Util.java).
LOG="$1"; WX="$2"; DELAY="$3"; shift 3
sleep "$DELAY"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
[ -f "$HERE/../local.env" ] && source "$HERE/../local.env"   # SYX_GAME_DIR, see build.sh
cd "${SYX_GAME_DIR:?set SYX_GAME_DIR (game install dir) in syx-multiplayer/local.env}" || exit 1
case "$(uname -s)" in
MINGW*|MSYS*|CYGWIN*)
  # The mod jar always comes from the real data dir (both instances run the same build).
  MOD="$(cygpath -m "$APPDATA")/songsofsyx/mods/SyxMultiplayer/V71/script/SyxMultiplayer.jar"
  [ -n "${SYX_DATA_HOME:-}" ] && export APPDATA="$(cygpath -w "$SYX_DATA_HOME")"
  JAVA="./jre/bin/java.exe"; [ -x "$JAVA" ] || JAVA="$HERE/../../tools/jdk21/bin/java.exe"
  # MSYS_NO_PATHCONV: keep the ';' classpath and the agent path exactly as written.
  MSYS_NO_PATHCONV=1 "$JAVA" "-javaagent:$MOD" -Xms512m -Xmx4096m -Dfile.encoding=UTF-8 "$@" \
    -cp "$MOD;base/script/000_Tutorial.jar;base/script/001_Tutorial.jar;SongsOfSyx.jar" \
    init.MainProcess > "$LOG" 2>&1 &
  PID=$!
  echo "$PID" > "$LOG.pid"
  wait $PID
  exit $?
  ;;
esac
MOD="$HOME/.local/share/songsofsyx/mods/SyxMultiplayer/V71/script/SyxMultiplayer.jar"
HOMEARG=(); [ -n "${SYX_DATA_HOME:-}" ] && HOMEARG=(-Duser.home="$SYX_DATA_HOME")
export DISPLAY="${DISPLAY:-:1}"
java "-javaagent:$MOD" -Xms512m -Xmx4096m -Dfile.encoding=UTF-8 "${HOMEARG[@]}" "$@" \
  -cp "$MOD:base/script/000_Tutorial.jar:base/script/001_Tutorial.jar:SongsOfSyx.jar" \
  init.MainProcess > "$LOG" 2>&1 &
PID=$!
# Place the game window once it appears (windowed mode, 1920x1080).
for i in $(seq 1 120); do
  sleep 2
  WIDS=$(for w in $(xdotool search --name "Songs of Syx" 2>/dev/null); do [ "$(xdotool getwindowpid $w 2>/dev/null)" = "$PID" ] && echo $w; done)
  if [ -n "$WIDS" ]; then
    for w in $WIDS; do xdotool windowmove "$w" "$WX" 0 2>/dev/null; done
    echo "placed window(s) $WIDS at x=$WX" >> "$LOG"
    break
  fi
done
wait $PID
