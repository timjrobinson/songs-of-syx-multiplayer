# Songs of Syx, played together.

[![Release](https://img.shields.io/github/v/release/Stonefletcher-Productions-LLC/stonefletcher-songs-of-syx-multiplayer)](https://github.com/Stonefletcher-Productions-LLC/stonefletcher-songs-of-syx-multiplayer/releases/latest)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE)
![Game: Songs of Syx V71.44](https://img.shields.io/badge/Songs%20of%20Syx-V71.44-8a6d3b)
![Status: experimental beta](https://img.shields.io/badge/status-experimental_beta-orange)

**One city. Every decision shared. A friend at your side.**

A free, open-source co-op mod for **[Songs of Syx](https://store.steampowered.com/app/1162750/Songs_of_Syx/)**.
One player hosts; friends join the same settlement from their own copies of the game. Plan
districts, run the economy, set the laws and fight the wars together through the game's own
menus, with a new **MULTIPLAYER** entry to bring you together.

**[Download the latest release](https://github.com/Stonefletcher-Productions-LLC/stonefletcher-songs-of-syx-multiplayer/releases/latest)** ·
[Install and host](#install-host-connect) ·
[What works](#what-works-and-where-the-limits-are) ·
[Report a problem](https://github.com/Stonefletcher-Productions-LLC/stonefletcher-songs-of-syx-multiplayer/issues/new/choose)

> **Experimental beta: start with two players and back up your saves.** Two-PC sessions with
> scripted play run without desyncs in our tests, and the first human sessions are under way.
> A complete co-op campaign, battles on two PCs and sessions of several hours have not been
> verified yet. Up to eight players can connect; more than two is untested.

## Install, host, connect

1. **Download** `SyxMultiplayer-<version>.zip` from the
   [latest release](https://github.com/Stonefletcher-Productions-LLC/stonefletcher-songs-of-syx-multiplayer/releases/latest). Every player needs **the same version**.
2. **Unzip it into your mods folder**: `%AppData%\songsofsyx\mods` on Windows (paste that into
   the Explorer address bar), so that `mods\SyxMultiplayer\_Info.txt` exists.
3. **Start Songs of Syx from Steam**, enable **Syx Multiplayer (Stonefletcher)** in the launcher's
   Mods tab, and launch. Load any save once: the mod asks you to quit and restart (it adds itself
   to the launcher settings). Quit the game and the launcher, then start again from Steam.
4. **Host:** main menu → **MULTIPLAYER** → **host a saved game** → pick a save.
5. **Your friend:** **MULTIPLAYER** → **friends hosting** → your game (through Steam, no port
   forwarding). Or type the host's address and press **join game**. They download your world
   and are in.

The game runs at the pace of the slower PC. Speed and pause are shared: anyone can pause.
Press **Enter** to chat; **Esc → multiplayer** shows the players, the Steam lobby and your
addresses. The host autosaves as **MP-AutoSave** every 10 minutes; host any save again to
continue the campaign.

<details>
<summary>Joining without Steam, Linux and macOS, updating and uninstalling</summary>

**Without Steam:** the host's game listens on TCP port **30599**. On the same network, use the
host's LAN address (shown in Esc → multiplayer). Over the internet, forward TCP 30599 on the
host's router and use the host's public IP, or put everyone on one virtual LAN (Tailscale,
ZeroTier). Allow Java through the firewall when Windows asks.

**Game data folder** (`<data>`; the mods folder is `<data>/mods`):

| OS | `<data>` |
|---|---|
| Windows | `%AppData%\songsofsyx` (paste into the Explorer address bar) |
| Linux | `~/.local/share/songsofsyx` |
| Linux, Steam snap | `~/snap/steam/common/.local/share/songsofsyx` |
| Linux, Steam Flatpak | `~/.var/app/com.valvesoftware.Steam/.local/share/songsofsyx` |
| Linux, game run through Proton | `<steam library>/steamapps/compatdata/1162750/pfx/drive_c/users/steamuser/AppData/Roaming/songsofsyx` |
| macOS | `~/Library/Application Support/songsofsyx` |


**Update:** replace the mod folder with the new zip's content; every player updates at the same time.

**Uninstall:** remove the `-javaagent:...` line from `<data>/settings/LauncherSettings.txt`
*first*, then delete the mod folder. If you delete the folder first, the game will not start
until that line is gone.

</details>

## What works, and where the limits are

| Feature | What you can do | Current limit |
| --- | --- | --- |
| Host and join | Host any save from the menu or in game; friends join through Steam or an address; late joiners download the world | The host's PC must stay in the session; no dedicated server |
| Shared city | Everyone can build, plan rooms, set work, laws, rations, research and trade | One room can be planned at a time (the second player waits, with a chat note) |
| World and war | Diplomacy, armies, raids, world battles and tactical battles are synced | City invasions and world raids pass on two PCs with scripted triggers; battles fought by two humans are not tested yet |
| Seeing each other | Cursors and chat; each player has their own camera, panels and world-map view | You see results, not the other player's screen |
| Staying in sync | Every PC checks its whole state against the host every 5 minutes; a drifted PC rejoins on its own in about a minute | A hitch of about a second at each check; long sessions are still being tested |
| Game speed | Shared speed and pause, up to the game's fastest speed | Capped automatically at what the slowest PC can simulate (shown in the status line) |
| Saves | Normal saves plus the host's rotating MP-AutoSave | The host's save is the authoritative one |

These summarize recorded test runs, not a promise that every action works. Every desync found
in two-PC testing so far is fixed, and the mod keeps watching for new ones.
[Player limitations](docs/limitations.md) ·
[Engineering status and evidence](docs/status-engineering.md) ·
[Campaign test checklist](docs/CAMPAIGN-TEST.md)

## What you need

- **Songs of Syx V71.44** on every PC (Steam, no beta branch). Other game versions are refused.
- The **same mod version** on every PC and, for a first session, no other code mods.
- **Windows** is the tested platform; Linux and macOS are supported by the mod but untested here.
- Backed-up saves, and patience for the occasional automatic resync.

## About the project

Songs of Syx simulates tens of thousands of citizens, so streaming the world is out. This mod
uses **deterministic lockstep**: every PC runs the full simulation and only player commands cross
the network, stamped with the tick they run on. The architecture is
[Tim Robinson's Syx Multiplayer](https://github.com/timjrobinson/songs-of-syx-multiplayer), a port
of [RimWorld Multiplayer](https://github.com/rwmt/Multiplayer). This fork, by
**Stonefletcher Productions**, is about making it hold up for long two-player campaigns.

<details>
<summary>How lockstep works here, and how we test it</summary>

- **Player actions are intercepted, not executed.** A click is turned into a command, cancelled
  locally, and executed by everyone (the clicker included) at the tick the host stamps.
- **The host is a relay and a clock.** Its simulation is the same as everyone else's.
- **Joining is a save transfer.** The host saves in memory; the joiner loads it and catches up.
- **Desyncs are detected twice over:** per-tick RNG fingerprints, and a full per-subsystem state
  comparison every 5 minutes. A drifted PC rejoins automatically.
- **Testing** runs on two real PCs: scripted play, RNG traces from both machines when they
  diverge, and a UI robot that clicks through the real menus, and randomly through the game on
  every PC, so actions whose effect stays on one PC are caught.
- **Static audits** scan the game's bytecode for the known desync patterns (UI code writing
  simulation state, per-PC randomness, overrides that bypass a synced method) and run with the
  test suite; a write watch flags any simulation write made outside a simulation step.

[Engineering status](docs/status-engineering.md) · [Development](docs/development.md) ·
[Session notes](docs/HANDOFF6.md) · [Sync coverage](docs/sync-coverage.md)

</details>

## Troubleshooting

| Symptom | What to do |
|---|---|
| No MULTIPLAYER entry in the main menu | The agent line is missing. Load a game once and restart, or add `-javaagent:<full path to SyxMultiplayer.jar>` to `JVM_ARGS2` in `<data>/settings/LauncherSettings.txt`. Check `<data>/logs/syxmp.log`. |
| "VERSION_MISMATCH" when joining | Host and joiner run different mod or game versions. Everyone installs the same release. |
| Cannot connect | Wrong address/port, firewall, or no port forwarding. Try the LAN first. The host's log shows `hosting on port`. |
| The game does not start at all after removing the mod | Remove the `-javaagent:` line from `LauncherSettings.txt`. |
| Something you did was not seen by the others | Look for `UNSYNCED (local only)` in `syxmp.log` and open a feature request with that line. |


## Reporting problems

Use the issue templates: **Desync report** for drifting games, **Crash / bug
report** for everything else. They explain which files we need; in short,
from **every** machine in the session:

- `<data>/logs/syxmp.log` (the mod's log)
- `<data>/logs/syxmp-desync-<time>.txt` (written when a desync is detected)
- for crashes, the game's own crash log from `<data>/logs/` or `hs_err_pid*.log`

Zip them per machine and attach the zips to the issue together with what the
players were doing at the time.


## Contributing

This is an **open-source project and contributions are welcome**: code, testing, bug reports and
documentation. Good places to start:

- **Play and report.** A [desync or crash report](https://github.com/Stonefletcher-Productions-LLC/stonefletcher-songs-of-syx-multiplayer/issues/new/choose)
  with logs from every PC is the most valuable contribution right now.
- **Sync the remaining actions.** Lines starting `UNSYNCED (local only)` in `syxmp.log` name an
  action that still runs on one PC only, with the screen it came from; each one is a small,
  self-contained fix.
- **Test other setups:** Linux, macOS, Steam Deck, more than two players, long campaigns.

You need your own copy of the game to build (the mod compiles against it; the game is never
committed). Start with [CONTRIBUTING.md](CONTRIBUTING.md) and [docs/development.md](docs/development.md).

## Credits and license

[MIT](LICENSE). Original mod by Tim Robinson; this fork by Stonefletcher Productions LLC.
The bundled [ASM](https://asm.ow2.io/) library is BSD-3-Clause; see
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md). Songs of Syx is made by Gamatron and is not
included: every player needs their own copy. This is an unofficial fan project, not affiliated
with Gamatron.
