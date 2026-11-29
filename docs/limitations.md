# Player limitations

What to expect from the current release, in plain terms. Engineering detail and
the test runs behind it: [status-engineering.md](status-engineering.md).

## Sessions

- **The host must stay.** There is no dedicated server: when the host quits, the
  session ends. Saves can be hosted again later by anyone.
- **Everyone runs the same versions.** The same game version (V71.44) and the same
  mod release on every PC; a mismatch is refused at join.
- **The slowest PC sets the pace.** Lockstep means every PC simulates every tick.
- **Use the same game language.** A few saved texts (tourist reviews, event messages) are
  written in the language of the PC that produced them; with different languages the state
  check can report a difference and resync for no real reason.
- **Developer and debug mode off.** The launcher's developer/debug options change a few game
  rules, so they must be the same (off) on every PC. Graphics settings can differ freely.
- **The game speed is limited to what every PC can sustain.** The host measures how long a
  simulation step takes on each PC and caps the speed for everyone; the status line says so
  when the limit is active.
- **More than two players** can connect (up to eight) but has not been tested.

## Playing together

- **One room at a time can be planned.** The game has a single room planner. While
  one player lays out a room, the other is told who is planning and waits until it
  is built or cancelled (or the planner is idle for 2 minutes).
- **Shared speed and pause.** Anyone can pause or change speed, for everyone.
  Opening your own menus does not pause the other player.
- **World-map battle prompts pause everyone** until one player decides.
- **You see results, not screens.** Each player has their own camera, panels and
  world-map view; you see the other player's cursor and chat.

## Stability

- **Automatic resyncs.** If a PC drifts from the host, it rejoins on its own in
  about a minute. Occasional resyncs are expected in this beta; please report them.
- **Short hitches.** About a second every 5 minutes (the full-state check) and on
  the host every 10 minutes (MP-AutoSave).
- **Not yet verified on two PCs:** tactical battles fought by two players, multi-hour
  sessions, large late-game cities. City invasions and world raids pass with scripted
  triggers.
- **Leaving asks first.** "Leave session" (and "stop hosting" for the host) in the
  multiplayer panel asks for confirmation; stopping hosting disconnects everyone.

## Saves

- **Vanilla autosave is off** in a session. The host writes a rotating
  `MP-AutoSave` every 10 minutes (3 kept); normal saving through the menu works.
- **The host's save is the authoritative one.**

## Display

- Windowed, borderless and fullscreen all come from the game's launcher (**Screen**:
  Borderless / Fullscreen / Windowed); the mod does not change them.
