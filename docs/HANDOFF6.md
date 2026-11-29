# Handoff 6 — Stonefletcher fork, first two-PC campaign milestone (2026-11-28)

Start with `HANDOFF5.md` for the state before this session. This session took
upstream 0.3.6 plus its unmerged PR #9 to a build two players can use for a long
campaign test, on Windows, with a real second PC.

## Test setup

- Host: this PC (Windows 11, game on Steam). Joiner: a second Windows PC on the
  same LAN (Ryzen 7 255, iGPU). Both V71.44, identical game jar and data.zip.
- Both instances run with isolated data homes, never the players' real profiles:
  host `.mp-test-home-host/`, local joiner `.mp-test-home/`, second-PC joiner
  `C:\SyxMP-test\joiner-home`. The game reads `%AppData%\songsofsyx`, so on
  Windows a second home is selected with `APPDATA`, not `-Duser.home`.
- `e2e/run-two-pc.sh` starts the host, publishes the build and a job through the
  relay (`tools/xfer/Xfer.java`, port 8766 on the LAN address; only java.exe is
  allowed through this PC's firewall, so the relay runs on the JDK), and waits for
  the second PC's `node-run.sh` to upload its logs (`tools/xfer/inbox/`).
  The second PC runs `e2e/node-agent.sh`, a poller for `dist/job.txt`.

## Bugs found and fixed

1. **First-run menu-join desync** (`SaveTransfer`). Reproduced twice on the second
   PC with a brand-new data home: sub-step fingerprints differed on every other
   sub-step from the first unpaused tick. With no sprite cache, `Initer.tryCreate`
   constructs GAME twice inside one load, so `gamesCreated` was already 2 when the
   first network load finished and the warm-up reload (HANDOFF3) was skipped. The
   decision now uses the count taken when the load started.
2. **Battle-order scratch leak** (`BattleSync`). `BATTLE_THREADS` hashed
   differently after every join, also on a local pair. Byte diff of the section:
   one int, `BattleOrderPath.dCount` of division 120 (30720 vs 0). Cause:
   `BattleOrderUpdater.Plan`'s static scratch (task/dest/path/prev/current) survives
   from an earlier game in the process and `init()` writes it into the first
   inactive division. The scratch is reset to construction state before binding.
3. **Home-lights desync** (`HOOK_HOME_RESCOUNT`). RNG traces from both PCs, ~25 min
   into the host's campaign (reproduced twice at timer ~17.4k/17.8k): the first
   differing draw was `Light.make` from `HomeInstance.use` -> `POINTLIGHTS.candle`
   on the host only. `HomeInstance.resourceAm` -> `resCount` -> `unuse` ->
   `turnOffLight` clears the lit bit and removes candles, and the UI (house panel,
   hover, render) calls `resourceAm`, so homes went dark per PC. In MP `resCount`
   runs only in the sim or a command (UI reads the last value). Same conditions
   afterwards: 8 min, no desync, 9/9 state checks. **Pattern to look for next:
   lazily refreshed caches with side effects, read by UI.**
3. **Shared room placer** (`PlacerLock`). Not a desync: the placer is one sim
   object, so staging any blueprint wiped another player's plan in progress. An
   issuer-side lock refuses staging (chat notice) while someone else's plan is
   non-empty and they were active in the last 2 minutes.
4. **Scripted joiner actions never ran for a menu joiner** (`DevAuto`), and ran
   while the game was still paused (commands executed after the area tool had
   already read empty state). Dev only.
5. **Trace files on Windows** went to `user.home/.local/share` (`RndTrace`,
   `VerbTrace`); now the game's data dir.
6. **Stale installs** (`build.sh`): a running game locks the jar on Windows and
   the atomic rename failed silently. The build now fails loudly.

## New mechanisms

- **State check** (`desync/StateCheck`, `SyncCoordinator`, `ClientSyncOpinion`,
  protocol 14). The hash command's per-section table rides along with the host's
  sync opinion for that window; each client compares its own. Every 5 minutes in
  normal play. Mismatch → resync, except per-player sections (COUNTS, views,
  MESSAGES) and any section that differs again right after a resync (tolerated for
  that host session). While a room plan is in progress the room sections are not
  compared: the issuer's planning instance carries UI-only tile flags (seen as 8
  bytes in `TMAP/...ROOMS` while a plan was held open; gone after construct).
- **MP autosave** (`client/MpAutosave`): host only, `MP-AutoSave` every 10 min,
  3 kept, deferred while a placer tool is active. Same save pipeline as join
  points; state checks stay ok across it.
- **Dev tools**: `-Dsyxmp.hashdump=SECTION[,SECTION]` writes a section's raw bytes
  per hash point (diff host vs joiner), `-Dsyxmp.battletrace=1`,
  `DebugAction` (DEBUG_TOOLS tool 1: run a game debug-panel action on every client)
  with `-Dsyxmp.autoraid=S[,ACTION]`, `-Dsyxmp.autobuild.hold=FRAMES`.

## Results

See the table in the README. All two-PC runs after fix 1 ran without a desync and
with every state check matching.

## Open

- MESSAGES differed between instances in a few local runs and could not be
  reproduced with dumps on; treated as per-player.
- Raids and tactical battles on two PCs: `-Dsyxmp.autoraid` exists but has not
  been run yet.
- Human play; sessions of hours; large late-game cities (the state check is a
  full in-memory save on every PC, about 0.7 s on Elote).
- The launcher's first-start agent install on a normal Steam install was not
  exercised by the harness (it bypasses the launcher).

## Addendum: first human sessions and the 0.5.0 desync work (2026-11-28/29)

Human play desynced every 2-3 minutes at 25x. Reproduced locally in two minutes by loading the
host's own save in the pair harness (host test home) with the joiner's camera elsewhere
(`JOINER_EXTRA="-Dsyxmp.autocamera=150,450"`).

How it was found, in order (each step is a reusable tool):
1. State check every few seconds: the first mismatching section (`SETT/ENTETIES`, then `ROOMS`).
2. `-Dsyxmp.entdump=1`: one citizen's whole-save hash differs, AI and stats equal -> `ESpeed.dir`.
3. `-Dsyxmp.hashdump=TMAP/settlement.room.main.ROOMS`: two bytes in `fData.spriteData` at the house
   next to that citizen; `-Dsyxmp.tileprobe` + the house probe: tiles of `Sprites$6/$8/$9` differ.
4. RNG trace of the house-creation sub-step: identical, and NO draw from `getData`, although the
   source draws `RND.rInt(4)` there -> the draw had been redirected (`VisualRnd`, `*Sprite*`).

Then the click-monkey with only one side clicking (`e2e/monkey-bisect.sh`) found the second
class with no command involved: UI reads refreshing lazy caches (`RecipeRatesPlayer.calc`,
`DataRaces.init`, `tmp.Data.cache`). See `agent/TickGuardVisitor`, `client/Determinism.tickGuard`
and `client/StateSettle`.

Rules learned:
- A matching RNG fingerprint only proves the same NUMBER of draws; a draw moved to another stream
  is invisible to it. The state check is what catches it.
- Any `if (key == GAME.updateI())` / `TIME.days().bitsSinceStart()` guard reachable from a getter
  is a UI-to-simulation leak unless the UI is kept from refreshing it.
- Lazily computed saved flags make identical games hash differently: settle them before hashing.
