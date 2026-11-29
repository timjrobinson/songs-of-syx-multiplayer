# Engineering status and evidence

What this fork changed over upstream 0.3.6, and the test runs behind the
claims in the README. Session-by-session detail: `HANDOFF6.md`.

## What this fork adds

Over upstream 0.3.6:

- **First-run join desync fixed.** A player joining from the main menu on a
  machine that had never run the game (no sprite cache) desynced within the
  first second, every time. The load builds the game twice in that case, which
  skipped the mod's warm-up reload.
- **Two-PC title desync fixed** (upstream's unmerged PR #9): titles are read
  from each player's profile and scale every worker's output; the host's titles
  now apply on every PC.
- **Home-lights desync fixed.** Looking at houses (panel, tooltips, rendering)
  refreshed a home's resource cache, which also turned its candles off on that
  PC only; relighting them later drew a random number on one PC. Found with RNG
  traces from both machines about 25 minutes into a campaign.
- **Battle-order leak fixed.** Leftover scratch data from an earlier game in the
  same process was saved into a division's orders, so battle state differed
  between players after every join.
- **Full-state checks.** Every 5 minutes all PCs hash their whole game state per
  subsystem at the same tick and compare with the host. A client that drifted
  resyncs on its own; sections that only differ per player (camera, profile
  counters, which messages you have seen) are reported, never acted on.
- **Multiplayer autosave.** Vanilla autosave is off in a session; the host now
  writes a rotating `MP-AutoSave` every 10 minutes (3 kept), so a crash costs
  minutes, not the campaign. Any of them can be hosted again.
- **Room-planning lock.** The game has one room planner: opening a blueprint
  wiped the room another player was laying out. Now the second player is told
  who is planning and waits until they build or cancel (or 2 idle minutes).
- **Windows development and testing.** Build, headless tests and the two-instance
  harness run under Git Bash on Windows; a two-PC harness drives a second
  machine over the LAN (see [development.md](development.md)).


## Test results

Two Windows PCs on a LAN (host: desktop, joiner: Ryzen 7 laptop), Elote example
city, scripted actions on both sides at speed 5. "State checks" are the full
per-subsystem comparisons against the host.

| Run | Conditions | Length | Desyncs | State checks |
|---|---|---|---|---|
| Before the first-run fix | joiner on a brand-new install | 8 s | 1 (every time) | – |
| After the first-run fix | brand-new install, host actions | 9 min | 0 | 9/9 |
| Joiner builds a room | host and joiner actions | 10 min | 0 | 21/21 |
| Planning lock | both players planning rooms | 6 min | 0 | 13/13 |
| Soak | resumed from an MP autosave, 6 autosaves, 228 actions | 30 min | 0 | 16/16 |
| Before the home-lights fix | host campaign ~25 min in | 7 min | 1 (reproduced twice) | 5/5 |
| After the home-lights fix | same conditions | 8 min | 0 | 9/9 |

Not yet covered by testing: human play (far more UI paths than the scripts),
battles and raids on two PCs, sessions of several hours. That is what the
campaign test in [docs/CAMPAIGN-TEST.md](CAMPAIGN-TEST.md) is for.


## Releases since

- **0.4.1**: crash when clicking into a focused text field of the multiplayer
  menu (found in the first human test).
- **0.4.2**: Steam joins now send the password (a host with a password refused
  every Steam joiner); Steam start-up retries; the host panel shows the Steam
  lobby state and this PC's addresses.
- **0.4.3**: dragging a line of overlapping items threw inside the deferred
  placement commands (host error, client crash in the first human test).
- **0.4.4**: the shared room planner could be replaced or emptied under another player's open
  room tool, which then crashed while drawing (second human test); planner ownership now starts
  when a blueprint is staged, and a dangling tool is closed. Other players' cursors no longer
  show over the Esc menu.
- **0.4.5**: a player dropped over Steam was stuck in an endless reconnect loop (Steam closes a
  connection without telling the other side); the host now tells such a client to rejoin, the
  client rejoins after 30 s without data from the host, and stray packets during a join are
  dropped instead of fatal. The state check and the MP autosave kept restarting their timers on
  every rejoin (one check and no autosave in a 15-minute session); fixed. The game window no
  longer auto-minimises when another application is clicked (borderless/fullscreen).
- **0.5.0**: the fast-play desync from the first human sessions, and the class of bug behind it.
  - *Per-PC randomness in saved state.* The mod moves "cosmetic" random draws to a per-client
    stream by class-name wildcard (`*Sprite*`, `*Animation*`...). That also caught
    `RoomSprite.getData` (the furniture layout stored per tile when a room is built, read by the
    simulation for the direction a citizen faces) and `AISTATES.AnimationArrays.get` (which
    speak/dance animation a citizen runs, i.e. their AI state and its duration). Every finished
    house was furnished differently on each PC. Found on the host's own city: RNG and entity
    traces identical, one citizen's facing and one house's tile data differing.
    `test/VisualRndAudit` lists every method the "cosmetic" assumption covers.
  - *UI reads refreshing simulation caches.* About 40 tick-keyed and 15 calendar-keyed lazy
    caches (recipe rates, guard power, per-race stat history, daily service roll-over...) were
    refreshed by whichever read came first, a UI panel included; many are incremental. A bytecode
    transform (`TickGuardVisitor`) rewrites the comparison so the UI never refreshes a cache the
    simulation owns. `test/TickGuardAudit` lists them.
  - *Lazily computed saved flags* (temporary boosts) are settled before the state is hashed.
  - *Commands during a join.* A command issued while a player was loading the world was never
    delivered to that player.
  - *Join points* no longer compare a whole-save hash (it contains per-player sections, so a
    third player joining was a false desync).
  - *Lazily computed army values.* Army supply needs and army/faction power carry a saved
    "computed" bit and are filled by the first reader, a world-map tooltip included; faction
    power also bakes in morale as of that moment. The simulation now computes them itself every
    Timer unit (`StateSettle.armies`), before any UI can.
  - *The simulation asking what the player is looking at.* The advisor only ticked while the
    city view was open, the serial killer waited while "the player" watched the victim zoomed
    in, and the earthquake camera shake drew from the shared RNG only with the city view open.
    All three ignore the local view in multiplayer.
  - *UI actions that were never commands.* `test/UiWriteAudit` lists every state-writing
    simulation method called straight from UI code that is not a synced command; it found the
    tourist permit toggle (first seen as a `TOURISTS` mismatch), depot prepare/unreserve, race
    list reordering, family-tree removal, hotspot reordering.
  - *Prompts opened by the simulation* (take routed invaders prisoner?) ran their answer on the
    clicking PC only; the answer is now a command (`PromptSync`).
  - *A graphics setting inside the simulation.* Whether water is frozen was "ice weather x the
    player's weather-effects setting" (`TWater.update`): two players with different graphics
    settings had different ice, so different walkable water all winter (found with the two test
    PCs on different settings: one citizen's bleed roll, then `SETT/ENTETIES`). The simulation
    now always uses the full value.
  - *Raid chances* used a player-army power figure refreshed at most every 100 game seconds by
    the first reader, the raids panel included; the simulation refreshes it itself now.
  - *Per-player flags in shared sections*: the event engine saves its message object including
    the "opened" flag; masked when comparing.
  - **Dynamic speed limit**: every PC reports how long a simulation step takes it; the host
    limits the game speed to what the slowest PC sustains, for everyone at the same tick (shown
    in the HUD). Protocol 16.

- **0.5.1**: overrides that bypassed a synced method (new `test/OverrideAudit`, run by `test.sh`:
  the hooks are per declaring class, so a subclass override runs unhooked).
  - *Region building purchases* (world map, region popup, Accept) charged the credits on the
    clicking PC only: `PCredits.inc` overrides the synced `FCredits.inc` without calling it.
  - *House upgrades* with the bottom-bar Upgrade tool happened on the clicking PC only
    (`HomeInstance` extends `RoomInstanceImp`, not the synced `RoomInstance`); benches and
    monuments (singleton rooms, per-tile `upgradeSet`) the same. Stockpile, guard post and pump
    upgrades did part of their work before reaching the synced base method.
  - *Arrest from the crime chart* was counted twice on the clicking PC.
  - The profile titles' "new" badge (cleared by hovering) is masked when comparing state.
  - Checked and clean: UI purity test, 500 single UI actions on three seeds, no saved-state change.

- **0.5.2**: pre-play pass.
  - *Leaving a session took one click* (in-game multiplayer panel, "leave session"): the
    two-PC click test dropped the joiner this way. Leaving and stopping hosting now ask first.
  - *Speed limit* no longer drops on a single slow moment: it comes down only when the slowest
    PC was slow for three checks in a row (6 s), and goes up at once.
  - A difference only in the per-player MESSAGES section is logged as an expected, passing check.
  - Verified: city invasions (small and medium, through combat and the end-of-invasion prompt)
    and world raids on two instances, 85/85 and 73/73 state checks; 15 minutes on two real PCs
    at mixed speeds up to 250x with both PCs clicking and an invasion, 61/61 checks with every
    game section equal.

## How the testing works

- Headless suite (`syx-multiplayer/test.sh`).
- Two instances on one PC and two real PCs over a LAN, driven by dev flags:
  scripted host and joiner actions, periodic full-state checks, RNG traces on
  desync (see [development.md](development.md)).
- **Bisecting monkey** (`e2e/monkey-bisect.sh`): one instance clicks at random, the other is an
  idle reference, with a state check every 5 seconds; the first mismatch names the state section
  and the clicks before it. `-Dsyxmp.hashdump=SECTION` then gives the bytes to diff.
- **Write watch** (`-Dsyxmp.writewatch=1`): every field and array store in the game's
  simulation classes is instrumented; a store outside a simulation step or a command (rendering,
  hover, a click that is not a command) is logged with its stack to `<logs>/syxmp-writes.txt`.
  Run it under the monkey and review the list: lazy caches show up too.
- **Sweeps**: `e2e/monkey-suite.sh "<seeds>" [seconds] [speed]`; `-Dsyxmp.monkey.view=sbattle|world|sett`
  pins the monkey to one view; `-Dsyxmp.rndtrace.ring=N` sets how many sub-steps of RNG trace
  are kept for a desync dump (the default 80 is often shorter than the detection delay).
  The two test homes deliberately use different graphics settings.
- **Audits** (run after a game update): `test/VisualRndAudit`, `test/TickGuardAudit`,
  `test/UiWriteAudit`, `test/OverrideAudit` (static bytecode scans of the game jar; the last one
  runs in `test.sh` and fails on an unreviewed override of a synced or hooked method).
- **UI purity test** (`-Dsyxmp.purity`): one instance holds the simulation still, does one UI
  action, and checks that no saved state changed.
- **User-like runs**: a UI robot feeds clicks and typing into the game's real
  input queue. It joins by clicking through the menu (`-Dsyxmp.uijoin`) and
  clicks randomly in game on every PC (`-Dsyxmp.monkey`); the state checks then
  catch any click whose effect stayed on one PC (logged as `UNSYNCED`, with the
  UI call site).
