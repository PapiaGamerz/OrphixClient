# ORPHIX Launcher on macOS

ORPHIX ships two separate Mac downloads. They are **not** interchangeable:

| Download | For | Check |
|---|---|---|
| `ORPHIX-Launcher-macOS-AppleSilicon.dmg` | M1/M2/M3/M4 Macs |  → About This Mac → Chip: Apple M… |
| `ORPHIX-Launcher-macOS-Intel.dmg` | Intel Macs |  → About This Mac → Chip: Intel … |

The website asks which chip before downloading, and the launcher's own updater only
ever fetches the dmg that matches the chip it is running on. An Intel build would run
on Apple Silicon through Rosetta (slowly); an Apple Silicon build does not start at all
on an Intel Mac. That is why there are two files instead of one.

## Install

1. Open the `.dmg`.
2. Drag **ORPHIX Launcher** into **Applications**.
3. Open it from Applications / Launchpad.

There is no Setup wizard on Mac (that is Windows-only); the drag into Applications is
the install. Game data lives in `~/Library/Application Support/OrphixClient`.
To uninstall, drag the app to the Trash; delete that folder too if you want the game
data gone.

## First open: Gatekeeper

Until the app is signed with an Apple Developer ID and notarized, macOS will say the
app "cannot be opened because the developer cannot be verified" (or, on newer macOS,
that Apple could not verify it is free of malware). This is expected for an unsigned
build. To open it anyway:

- **Right-click** (Control-click) ORPHIX Launcher in Applications → **Open** → **Open**, or
- System Settings → Privacy & Security → scroll down → **Open Anyway**.

Only do this for a dmg downloaded from the official ORPHIX release page.

### Signing + notarization (maintainer)

This needs a paid Apple Developer Program membership ($99/year) — there is no free
route to a warning-free download. Once enrolled:

1. Create a **Developer ID Application** certificate and export it as a `.p12`.
2. Add GitHub repository secrets: `MAC_CERT_P12_BASE64`, `MAC_CERT_PASSWORD`,
   `MAC_SIGN_IDENTITY` (e.g. `Developer ID Application: Your Name (TEAMID)`), plus
   notarization credentials (`APPLE_ID`, `APPLE_TEAM_ID`, an app-specific password).
3. Import the certificate into a temporary keychain in `.github/workflows/macos.yml`
   before the build step. `scripts/package-macos.sh` already signs when
   `ORPHIX_MAC_SIGN_IDENTITY` is set, using `scripts/macos-entitlements.plist`
   (hardened runtime; the JIT / unsigned-executable-memory entitlements are required
   because the bundled JVM and LWJGL load native code).
4. Notarize and staple the dmg:
   `xcrun notarytool submit <dmg> --apple-id … --team-id … --password … --wait`
   then `xcrun stapler staple <dmg>`.

After that, Gatekeeper opens the app with no warning.

## Building

A `.dmg` can only be built on a Mac (jpackage limitation). Two ways:

- **CI (normal route):** push a version tag, or run the *macOS ORPHIX Launcher*
  workflow manually from the Actions tab. It builds Apple Silicon on `macos-14` and
  Intel on `macos-15-intel` and attaches both dmgs to the release.
  (`macos-13` was the old Intel label and is being retired; if the Intel job reports
  no runner, update the label in `.github/workflows/macos.yml`.)
- **Locally on a Mac:** `bash scripts/package-macos.sh` with JDK 21+ and Maven.
  It builds for the chip of the Mac you run it on.

The app icon is `src/main/packaging/orphix.icns`, generated from
`src/main/resources/images/orphix_512.png`.

## How the Mac build differs inside

- Data folder: `~/Library/Application Support/OrphixClient` (not `%APPDATA%`).
- Java runtime for Minecraft: downloaded from Adoptium for `mac` + the exact chip
  (`aarch64` on Apple Silicon, `x64` on Intel) — never an Intel runtime under Rosetta.
- Minecraft launch adds `-XstartOnFirstThread`, which LWJGL/GLFW requires on macOS,
  and library rules are matched on OS **and** CPU so arm64 natives are picked on
  Apple Silicon.
- Discord Rich Presence uses the unix socket `$TMPDIR/discord-ipc-0…9` instead of the
  Windows named pipe.
- Updates download the matching dmg and open it; drag the new app over the old one in
  Applications. (Windows replaces itself automatically; a signed Mac app cannot
  silently replace itself the same way.)
- The Windows Setup wizard, registry registration and Start Menu shortcuts are
  Windows-only and never run on Mac.
- `orphix://` browser sign-in links: on Windows the launcher registers the protocol in
  the registry. On Mac the scheme must be declared in the app bundle's `Info.plist`
  (`CFBundleURLTypes`) and handled via `Desktop.setOpenURIHandler`. That is **not**
  wired up yet — browser sign-in hand-off on Mac is a known gap to close before
  advertising it. Email/password and offline play are unaffected.
