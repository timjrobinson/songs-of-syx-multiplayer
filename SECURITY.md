# Security

## What the mod does on your machine

- It runs inside the game's Java process as a Java agent, added to the game's
  launcher settings (`JVM_ARGS2` in `<data>/settings/LauncherSettings.txt`) the
  first time the mod is enabled. Removing that line disables it.
- **Hosting opens a network port**: TCP 30599 by default, for anyone who can reach
  your PC. Use a join password for sessions reachable from the internet, and only
  forward the port while you host.
- Through Steam, hosting opens a **friends-only** lobby; connections go through
  Steam's relay.
- Players in a session send each other game commands, chat and the host's save.
  Only play with people you trust: the mod is built for co-op among friends, not
  for public servers, and a modified client could send arbitrary game commands.
- When the game was not started by Steam, the mod writes `steam_appid.txt`
  (containing the game's app id) into the game folder so Steam can connect.

## Reporting a vulnerability

Please report security problems privately through GitHub's
[security advisories](https://github.com/Stonefletcher-Productions-LLC/stonefletcher-songs-of-syx-multiplayer/security/advisories/new)
rather than a public issue. Include the mod version and steps to reproduce.
