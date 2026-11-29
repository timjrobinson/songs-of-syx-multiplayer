# Player limitations

What to expect from the current release, in plain terms. Engineering detail and
the test runs behind it: [status-engineering.md](status-engineering.md).

## Sessions

- **The host must stay.** There is no dedicated server: when the host quits, the
  session ends. Saves can be hosted again later by anyone.
- **Everyone runs the same versions.** The same game version (V71.44) and the same
  mod release on every PC; a mismatch is refused at join.
- **The slowest PC sets the pace.** Lockstep means every PC simulates every tick;
  a slow PC slows the game for everyone.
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
- **Not yet verified on two PCs:** raids, tactical battles, multi-hour sessions,
  large late-game cities.

## Saves

- **Vanilla autosave is off** in a session. The host writes a rotating
  `MP-AutoSave` every 10 minutes (3 kept); normal saving through the menu works.
- **The host's save is the authoritative one.**

## Known issues

- Fullscreen is not available while hosting or joining on some setups (under
  investigation).
- Other players' cursors can show while you are in the game's menu (fix pending).
