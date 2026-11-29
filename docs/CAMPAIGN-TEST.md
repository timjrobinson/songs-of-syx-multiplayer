# Two-player campaign test

A checklist for the first long human co-op session. The automated two-PC runs
(docs: `syx-multiplayer/e2e/run-two-pc.sh`) cover scripted actions only; this
test is about what people actually click.

## Setup (both PCs)

1. Same game version on both: **V71.44** (Steam, no beta branch).
2. Same mod build on both: unzip `SyxMultiplayer-<version>.zip` into
   `%AppData%\songsofsyx\mods\` so that `mods\SyxMultiplayer\_Info.txt` exists.
   The join is refused if the builds differ.
3. Start the game through Steam, enable **Syx Multiplayer** in the launcher's
   Mods tab, launch. Disable other code mods for this test.
4. Load any save once; the mod asks you to quit and restart (it adds itself to
   the launcher settings). Quit the game and the launcher, start again. The
   main menu now has **MULTIPLAYER**.

## Hosting and joining

- Host: MULTIPLAYER, then "host a saved game", pick the save. Windows Firewall
  asks about Java the first time: allow it on private networks.
- Joiner: MULTIPLAYER, enter the host's **LAN** address (e.g. `192.168.1.x`),
  a name, "join game". Over the internet: a VPN-style LAN (Tailscale) or port
  forwarding of TCP 30599 on the host.
- With Steam running on both, the friends-only lobby ("friends hosting") is
  the alternative to an address.

## What to do during the session

Play normally, and make sure both players do each of these at least once:

- Build rooms (both players, including at the same time: the second player
  should get "<name> is planning a room" and be blocked until the first builds
  or cancels).
- Change work priorities, laws, rations, immigration, education.
- Research, trade and diplomacy, events/choices.
- Recruit, a raid or invasion, a tactical battle (both players giving orders).
- Save from the menu, quit, host that save again, rejoin.
- Leave running for a long stretch at high speed.

## What to watch for and report

- **"desync detected ... resyncing"** in chat: the joiner rejoins on its own in
  under two minutes. Note the time and what either player had just done.
- **"STATE MISMATCH"** (log only) or a resync after a state check.
- Anything one player did that the other did not see.
- Crashes, long freezes.

After the session, collect from **both** PCs: `%AppData%\songsofsyx\logs\`
(`syxmp.log`, any `syxmp-desync-*.txt`) and the game's crash logs if any.

## Known limits of this build

- The game runs at the pace of the slower PC.
- A full-state check every 5 minutes and the host's autosave every 10 minutes
  each cause a hitch of about a second.
- Battles, raids and multi-hour sessions have not been tested on two PCs yet;
  this session is the test.
