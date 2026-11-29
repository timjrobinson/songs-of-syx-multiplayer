Syx Multiplayer (Stonefletcher) — co-op multiplayer for Songs of Syx (V71)
==========================================================================
A continuation of Tim Robinson's Syx Multiplayer (MIT) by Stonefletcher Productions.

Every player needs: the same game version (V71.44), this exact mod version,
and the mod ENABLED in the launcher's Mods tab.

Full guide, troubleshooting and issue reporting:
  https://github.com/Stonefletcher-Productions-LLC/stonefletcher-songs-of-syx-multiplayer

INSTALL (every PC)
  1. Unzip so that you get this folder layout inside the game's mods folder:
        <mods>/SyxMultiplayer/_Info.txt
        <mods>/SyxMultiplayer/V71/script/SyxMultiplayer.jar
     <mods> is:
        Windows:  %AppData%\songsofsyx\mods
        Linux:    ~/.local/share/songsofsyx/mods
                  (Steam snap: ~/snap/steam/common/.local/share/songsofsyx/mods
                   Flatpak:    ~/.var/app/com.valvesoftware.Steam/.local/share/songsofsyx/mods
                   Proton:     <steam library>/steamapps/compatdata/1162750/pfx/drive_c/
                               users/steamuser/AppData/Roaming/songsofsyx/mods)
        macOS:    ~/Library/Application Support/songsofsyx/mods
  2. Start the game and enable "Syx Multiplayer" in the launcher's Mods tab.
  3. The first time the game starts with the mod enabled, the mod writes
     itself into the launcher settings. Load any game once: a dialog asks
     you to QUIT and RESTART (quit the launcher too). After the restart the
     main menu has a MULTIPLAYER entry.
     (Under the hood: the mod needs a Java agent; it adds
      "-javaagent:<path to SyxMultiplayer.jar>" to JVM_ARGS2 in
      <data>/settings/LauncherSettings.txt. You can add that line by hand.
      Check <data>/logs/syxmp.log for "agent auto-install:" if it does not work.)

UNINSTALL
  Remove the "-javaagent:..." line from <data>/settings/LauncherSettings.txt
  FIRST (or use "MP: uninstall agent" in the developer debug panel), then
  delete the mod folder. If you delete the folder first the game will not
  start until that line is removed by hand.

HOSTING
  Main menu > MULTIPLAYER > set a password (optional), max players, whether
  to pause when someone joins > "host a saved game" > pick a save. The game
  loads and hosts on TCP port 30599 (change the port field first if needed).
  Or: while playing, Esc > multiplayer > "host this game".
  The other players need to reach that port: same LAN works out of the box
  (allow the game through the firewall when asked); over the internet,
  forward the port on the host's router or use a VPN-style tool.

JOINING
  Main menu > MULTIPLAYER > enter the host's address (e.g. 192.168.1.20 or
  host:port), a username and the password if the host set one > "join game".
  You download the host's world, load it, catch up and play.

IN GAME
  Everyone sees everyone's cursor. Enter opens the chat; Esc > multiplayer
  shows players, latency and lets you leave. Chat commands: /players,
  /help; host only: /kick <name>, /joinpoint (fresh join baseline).

WHAT TO EXPECT
  - One shared settlement, everybody controls everything. Speed/pause is
    shared. The host's save is the authoritative one.
  - Autosave: vanilla autosave is off in multiplayer; instead the HOST writes
    "MP-AutoSave" every 10 minutes (3 kept). Saving through the menu works
    as usual. Host any of these saves again to continue the campaign.
  - Room planning: the game has ONE room planner. While another player is
    laying out a room, you cannot open a room blueprint (a chat line says
    who); it frees up when they build or cancel, or after 2 idle minutes.
  - Every 5 minutes all PCs compare their full game state (a short hitch).
    If one has drifted it resyncs on its own; you see a chat line.
  - Nearly every action the UI offers is synced: map tools, rooms and all
    room settings, work priorities, laws, decrees, policies, research,
    events, diplomacy and tribute, divisions and world armies, recruiting,
    tactical battle orders, world battle prompts (including generated
    tactical battles), renames, colours, map marks, home/workplace
    assignment, move orders, room copy and saved prints.
  - Still local by design: developer/debug buttons and profile colour masks.
  - A desync (the mod detects it; the drifted client rejoins automatically,
    10-20 s) means a bug. Please report it with the logs (below).
  - Started through Steam, hosting opens a friends-only lobby: friends see
    "Join Game" and a "friends hosting" list (Steam relay, no port
    forwarding). Turn it off with steam=0 in
    <data>/settings/SyxMultiplayer.txt.

LOGS / REPORTING
  <data>/logs/syxmp.log on every machine. On a desync a report
  syxmp-desync-<time>.txt is written next to it. Open an issue at
  https://github.com/Stonefletcher-Productions-LLC/stonefletcher-songs-of-syx-multiplayer/issues using the
  "Desync report" or "Crash / bug report" template and attach the host's and
  the joiner's files along with what you were doing. Lines "UNSYNCED (local
  only)" name an action that still needs syncing.
