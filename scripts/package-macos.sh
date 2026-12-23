#!/usr/bin/env bash
# Builds the macOS app: "ORPHIX Launcher.app" inside a .dmg, with its own Java runtime
# (players do not need Java installed). Run this ON A MAC - jpackage cannot build a
# Mac app from Windows or Linux. CI does it on GitHub's Mac runners
# (.github/workflows/macos.yml): macos-14 for Apple Silicon, an Intel runner for Intel.
#
#   bash scripts/package-macos.sh [out-dir]
#
# The dmg name depends on the chip of the machine building it, which is exactly the
# chip the download is for:
#   arm64  -> ORPHIX-Launcher-macOS-AppleSilicon.dmg
#   x86_64 -> ORPHIX-Launcher-macOS-Intel.dmg
# These are the names the website's chip picker and the launcher's updater look for.
#
# Needs JDK 21+ (with jpackage) and Maven. Signing/notarization is optional and only
# happens when the ORPHIX_MAC_SIGN_IDENTITY env var is set - see docs/MACOS.md.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
out="${1:-$root/dist}"
mkdir -p "$out"
out="$(cd "$out" && pwd)"

version="$(sed -n 's:.*<version>\([0-9][^<]*\)</version>.*:\1:p' "$root/pom.xml" | head -1)"
arch="$(uname -m)"
case "$arch" in
  arm64)  chip="AppleSilicon"; fx_classifier="mac-aarch64" ;;
  x86_64) chip="Intel";        fx_classifier="mac" ;;
  *) echo "Unsupported Mac architecture: $arch" >&2; exit 1 ;;
esac
echo "ORPHIX Launcher $version for macOS $chip ($arch)"

# 1) fat jar, with the JavaFX natives for this chip (pom profile mac-aarch64 / mac-x64)
build="$out/build-$chip"
(cd "$root" && mvn -q package -DskipTests \
  "-Dorphix.buildDir=$build" "-Dorphix.version=$version" \
  "-Dorphix.target=$fx_classifier")

in_dir="$out/input-$chip"
rm -rf "$in_dir"; mkdir -p "$in_dir"
cp "$build/orphix-client-$version.jar" "$in_dir/"

# 2) .app + .dmg with a trimmed Java runtime (same module set as the Windows build)
modules='java.base,java.desktop,java.naming,java.net.http,java.scripting,java.security.jgss,java.sql,jdk.httpserver,jdk.jfr,jdk.jsobject,jdk.management,jdk.unsupported,jdk.xml.dom,jdk.crypto.ec,jdk.naming.dns,jdk.charsets,jdk.localedata,jdk.zipfs'

sign_args=()
if [ -n "${ORPHIX_MAC_SIGN_IDENTITY:-}" ]; then
  # Developer ID signing: hardened runtime + entitlements are required for notarization.
  sign_args=(--mac-sign --mac-signing-key-user-name "$ORPHIX_MAC_SIGN_IDENTITY"
             --mac-entitlements "$root/scripts/macos-entitlements.plist")
  echo "Signing with: $ORPHIX_MAC_SIGN_IDENTITY"
else
  echo "Unsigned build (no ORPHIX_MAC_SIGN_IDENTITY). Gatekeeper will warn on first open - see docs/MACOS.md"
fi

rm -f "$out/ORPHIX Launcher-$version.dmg"
jpackage --type dmg \
  --name 'ORPHIX Launcher' \
  --app-version "$version" \
  --vendor 'PapiaGamerzYT' \
  --copyright 'Copyright (c) PapiaGamerzYT' \
  --description 'ORPHIX Launcher for Minecraft' \
  --icon "$root/src/main/packaging/orphix.icns" \
  --input "$in_dir" \
  --main-jar "orphix-client-$version.jar" \
  --main-class com.papia.Main \
  --add-modules "$modules" \
  --jlink-options '--strip-debug --no-header-files --no-man-pages --compress=zip-6' \
  --java-options '-Xms64m' \
  --java-options '-XX:+UseSerialGC' \
  --java-options '-XX:TieredStopAtLevel=1' \
  --java-options '-Dfile.encoding=UTF-8' \
  --mac-package-name 'ORPHIX Launcher' \
  --mac-package-identifier 'bond.orphix.launcher' \
  --mac-dmg-content "$root/scripts/macos-dmg-readme.txt" \
  ${sign_args[@]+"${sign_args[@]}"} \
  --dest "$out"

# 3) rename to the fixed download name + checksum for GitHub Releases
dmg="$out/ORPHIX-Launcher-macOS-$chip.dmg"
mv -f "$out/ORPHIX Launcher-$version.dmg" "$dmg"
(cd "$out" && shasum -a 256 "$(basename "$dmg")" > "$(basename "$dmg").sha256")
rm -rf "$in_dir"

echo ""
echo "DMG: $dmg"
cat "$dmg.sha256"
