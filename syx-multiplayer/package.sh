#!/usr/bin/env bash
# Build the mod and package a distributable zip: dist/SyxMultiplayer-<version>.zip
# Set SYXMP_VERSION to control the version (releases do); default dev-<sha>.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJ="$(dirname "$ROOT")"
SYX_INSTALL="${SYX_INSTALL:-1}" "$ROOT/build.sh" >/dev/null
VER="$(cat "$ROOT/out/VERSION")"
STAGE="$ROOT/out/dist/SyxMultiplayer"
rm -rf "$ROOT/out/dist"; mkdir -p "$STAGE/V71/script" "$ROOT/dist"
cp "$ROOT/out/_Info.txt" "$STAGE/_Info.txt"
cp "$ROOT/mod/README.txt" "$STAGE/README.txt"
cp "$PROJ/LICENSE" "$STAGE/LICENSE.txt"
cp "$ROOT/out/SyxMultiplayer.jar" "$STAGE/V71/script/SyxMultiplayer.jar"
ZIP="$ROOT/dist/SyxMultiplayer-$VER.zip"
rm -f "$ZIP"
if command -v zip >/dev/null 2>&1; then
    (cd "$ROOT/out/dist" && zip -qr "$ZIP" SyxMultiplayer)
else  # Git Bash on Windows ships no zip: the JDK's jar writes a plain zip
    JDK="${SYX_JDK:-$PROJ/tools/jdk21}"
    (cd "$ROOT/out/dist" && "$JDK/bin/jar" --create --no-manifest --file "$ZIP" SyxMultiplayer)
fi
echo "packaged $ZIP"; unzip -l "$ZIP"
