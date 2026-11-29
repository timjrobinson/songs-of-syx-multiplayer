# Development


See [CONTRIBUTING.md](../CONTRIBUTING.md) for setup, the PR workflow and how
releases are cut (locally, with `make release`), and `../CLAUDE.md` for the technical map (game internals,
port design decisions, determinism rules). Deep-dive docs live in `docs/`:
`HANDOFF6.md` is the latest session summary, `sync-coverage.md` lists every
synced action, `sos-internals.md` and `rimworld-mp-architecture.md` are the
surveys the port is built on.

Quick start (you need your own copy of the game):

```sh
make setup                                                       # ASM + a JDK 21 into tools/
cp syx-multiplayer/local.env.example syx-multiplayer/local.env   # set SYX_GAME_DIR
make test                                                        # build, headless tests, install into your mods folder
```

`make build` builds and installs, `make release` publishes the next version
(see CONTRIBUTING.md), `make help` lists the rest.

## Windows

Everything runs in Git Bash. `make` is not needed: call the scripts directly
(`syx-multiplayer/setup-tools.sh --jdk` fetches ASM and a Windows Temurin 21). Stop running games before a build:
Windows locks the installed jar (`syx-multiplayer/e2e/kill-games.sh`).

## Testing

- `syx-multiplayer/test.sh`: headless suite (no game window).
- `syx-multiplayer/e2e/run-pair.sh [JVM flags]` then `e2e/wait-local.sh <s>`:
  host and joiner on one PC, each with its own isolated data home.
- `syx-multiplayer/e2e/run-two-pc.sh <label> <seconds> [JVM flags]`: host here,
  joiner on a second PC that runs `e2e/node-agent.sh` (a job poller). The host
  serves the build and receives the joiner's logs through a small LAN relay
  (`tools/xfer/Xfer.java`, started by the script). `FRESH=1` gives the joiner a
  brand-new data home (a first-ever install).
- Useful dev flags: `-Dsyxmp.autoact=1` (host actions), `-Dsyxmp.autobuild=1`
  (joiner builds a room), `-Dsyxmp.autoraid=S` (raiders every S seconds),
  `-Dsyxmp.statecheck.minutes=N`, `-Dsyxmp.autosave.minutes=N`,
  `-Dsyxmp.hashdump=SECTION` (raw bytes of a state section for diffing),
  `-Dsyxmp.rndtrace=1 -Dsyxmp.noresync=1` (per-draw RNG trace on desync).

Reference targets: Songs of Syx **V71.44** (Java 16 bytecode on the bundled
Temurin 21 JRE); RimWorld Multiplayer **0.11.5**, wire protocol 54.


## How it works

- **Deterministic lockstep.** Every client runs the full simulation. Nothing
  about the world is streamed; only *player commands* (place a room, change a
  law, set game speed...) go over the network.
- **The server is a dumb relay and clock.** It never simulates. It stamps
  each command with the tick it must execute on, rebroadcasts it, and
  advances a `tickUntil` window telling clients how far they may simulate.
  Clients refuse to pass a tick boundary until they hold every command the
  server says it sent for that window.
- **Player actions are intercepted, not executed.** A click is serialized
  into a command, cancelled locally, and executed by everyone (the clicker
  included) when the server echoes it back. The simulation only ever changes
  inside a tick or a command.
- **Joining = save transfer.** The host saves in memory, ships the save to
  the joiner, who loads it and fast-forwards through the command log.
- **Desync detection.** Clients exchange rolling RNG fingerprints per tick
  window; a mismatch pauses, writes a report and resyncs the drifted client.

Songs of Syx is a good lockstep target: a fixed 1/16 s sim sub-step, one
global seedable RNG (reseeded per sub-step and per command, which makes UI
RNG use harmless), full shipped sources, index-stable object IDs, and a save
system that can run in memory for state transfer and desync hashing. The mod
jar doubles as a Java agent (bundled ASM) that redirects the frame loop to
the mod's tick controller and injects interception guards at the entry of
synced methods, playing the role Harmony plays for RimWorld.

