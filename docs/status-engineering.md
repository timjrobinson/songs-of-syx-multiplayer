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
- **Under investigation:** desyncs every few minutes at 25x speed in a human session; reproduced
  on the host's city, narrowed to one citizen's facing direction next to a house that just
  finished construction.

## How the testing works

- Headless suite (`syx-multiplayer/test.sh`).
- Two instances on one PC and two real PCs over a LAN, driven by dev flags:
  scripted host and joiner actions, periodic full-state checks, RNG traces on
  desync (see [development.md](development.md)).
- **User-like runs**: a UI robot feeds clicks and typing into the game's real
  input queue. It joins by clicking through the menu (`-Dsyxmp.uijoin`) and
  clicks randomly in game on every PC (`-Dsyxmp.monkey`); the state checks then
  catch any click whose effect stayed on one PC (logged as `UNSYNCED`, with the
  UI call site).
