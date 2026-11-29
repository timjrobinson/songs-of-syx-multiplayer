#!/usr/bin/env bash
# Stop TEST game instances and wait until they are gone, so ports and windows are free for the
# next pair. A test instance runs the game's main class with at least one -Dsyxmp. dev flag; a
# player's own game (launched normally, no dev flags) is never touched, even on a dev PC.
# (Never pkill -f: it matches the calling shell.)
case "$(uname -s)" in
MINGW*|MSYS*|CYGWIN*)
  powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { \$_.CommandLine -like '*init.MainProcess*' -and \$_.CommandLine -like '*-Dsyxmp.*' } | ForEach-Object { Stop-Process -Id \$_.ProcessId -Force; 'killed test instance ' + \$_.ProcessId }"
  sleep 1; exit 0 ;;
esac
pids() {
  for p in $(pgrep -x java); do
    c="$(tr '\0' ' ' < /proc/$p/cmdline 2>/dev/null)"
    case "$c" in *init.MainProcess*-Dsyxmp.*|*-Dsyxmp.*init.MainProcess*) echo "$p" ;; esac
  done
}
for p in $(pids); do kill "$p" 2>/dev/null && echo "killed test instance $p"; done
for i in $(seq 1 30); do [ -z "$(pids)" ] && exit 0; sleep 0.5; done
for p in $(pids); do kill -9 "$p" 2>/dev/null && echo "force-killed test instance $p"; done
sleep 1
