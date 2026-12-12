<p align="center">
  <img src="docs/images/orphix-logo.png" alt="ORPHIX Client" width="560">
</p>

<p align="center">
  <a href="https://github.com/PapiaGamerz/OrphixClient/releases/latest"><b>Download for Windows</b></a>
  &nbsp;·&nbsp;
  <a href="https://discord.gg/2SSs3aBMWQ"><b>Discord</b></a>
</p>

# ORPHIX Client — Minecraft Launcher

ORPHIX is a Minecraft: Java Edition launcher for Windows with its own client mod.
It sets up Fabric, the ORPHIX Client mod and performance mods for you, so a new profile
is ready to play in one click.

> ORPHIX is not an official Minecraft product and is not approved by or associated with
> Mojang or Microsoft.

## Download (Windows)

Get the newest version from the **[Releases page](https://github.com/PapiaGamerz/OrphixClient/releases/latest)**:

| File | What it is |
|---|---|
| **`ORPHIX-Client-Setup.exe`** (≈80 KB) | Small Setup that downloads the newest ORPHIX and installs it. Easy to share. |
| **`ORPHIX-Launcher-Setup.exe`** (≈93 MB) | Offline Setup with everything inside. No download needed while installing. |

Open either one and follow the Setup: accept the terms, choose a folder, install.
Java is built in, so nothing else has to be installed. ORPHIX then appears in the Start menu
(search "ORPHIX") and under Settings → Apps, where it can be uninstalled.

Windows may show "Windows protected your PC" because ORPHIX is not code-signed yet:
click **More info → Run anyway**.

**Requirements:** Windows 10 or 11 (64-bit), about 200 MB for ORPHIX plus space for Minecraft,
and a Minecraft: Java Edition account to play online.

## Screenshots

<p align="center">
  <img src="docs/images/launcher-home.png" alt="ORPHIX Launcher home" width="840">
</p>

| Create a profile | Explore mods |
|---|---|
| <img src="docs/images/launcher-versions.png" alt="Versions and profile types" width="410"> | <img src="docs/images/launcher-explore.png" alt="Explore Modrinth mods" width="410"> |

| Looks (3D skin preview) | ORPHIX Cape |
|---|---|
| <img src="docs/images/launcher-looks.png" alt="Looks page" width="410"> | <img src="docs/images/orphix-cape.png" alt="ORPHIX cape" width="200"> |

## Features

**Launcher**
- Profiles for Vanilla, Fabric and ORPHIX (Fabric + ORPHIX Client + performance mods), each with
  its own mods, worlds, RAM, Java and JVM settings
- Creating a Fabric/ORPHIX profile installs Fabric API, ORPHIX Client, Sodium and Lithium
  (ORPHIX profiles also add FerriteCore, ImmediatelyFast and EntityCulling where available)
- The right Java for each Minecraft version is downloaded automatically (8, 17, 21 or 25)
- Microsoft sign-in (official login page, automatic token refresh) and offline accounts
- Skins: your Microsoft skin is shown, new skins can be uploaded to your account, 3D preview
- Mods page: browse and install from Modrinth, enable/disable, update check, dependency and
  conflict report
- Servers list with live status and one-click join
- Updates itself from GitHub Releases (download, checksum, backup and rollback)

**ORPHIX Client (in game)**
- ORPHIX loading screen and main menu
- ORPHIX Settings (Right Shift): FPS presets, zoom, HUD, player and client options
- Smooth zoom (C), HUD with FPS / coordinates / memory, ORPHIX badge before names,
  your own nameplate in F5
- ORPHIX cape for members of the [ORPHIX Discord](https://discord.gg/2SSs3aBMWQ)
- Supported Minecraft versions: **26.4, 1.21.11 and 1.20.1**. Other versions get Fabric and the
  performance mods without ORPHIX Client.

The Discord link, ORPHIX cape and friends need the ORPHIX backend (`orphix-backend/`) to be
running online; until it is deployed these pages say so.

## Project structure

```
OrphixClient/
├── src/main/java/com/papia/          ORPHIX Launcher (Java 17+, JavaFX)
│   ├── Main.java                     entry point (Setup wizard, uninstall or launcher)
│   ├── install/                      built-in Setup wizard and uninstaller
│   ├── manager/                      profiles, launching, Java, Fabric, Modrinth, accounts, updater
│   ├── services/                     client for the ORPHIX backend
│   └── ui/                           main window and pages
├── src/main/resources/orphix-mod/    ORPHIX Client jars bundled with the launcher
├── orphix-client-mod/                ORPHIX Client Fabric mod for Minecraft 26.4
├── orphix-client-mod-1.21/           ORPHIX Client for Minecraft 1.21.11
├── orphix-client-mod-1.20/           ORPHIX Client for Minecraft 1.20.1
├── orphix-backend/                   Discord link, cape and friends service (see its README)
├── scripts/
│   ├── package-windows.ps1           builds the app, zip and both Setup programs
│   ├── sign-windows.ps1              Authenticode signing (when a certificate is configured)
│   └── bootstrapper/OrphixSetup.cs   source of the Setup programs
├── docs/CODE_SIGNING.md              how to remove "Unknown publisher"
└── .github/workflows/release.yml     builds and publishes a release when a v* tag is pushed
```

## Where ORPHIX keeps your data

`C:\Users\<you>\.orphix-client\`: profiles (with their mods and worlds), accounts, settings and
downloaded Minecraft files. You can move game data in **Settings → Game Data Directory**.
Updates never touch this folder. Uninstalling asks whether to delete it.

## Building from source

Requirements: JDK 21 (with `jpackage`), Maven 3.8+, Windows for packaging.

```powershell
mvn javafx:run                                    # run the launcher
mvn package                                       # fat jar in target/
powershell -File scripts\package-windows.ps1      # app, zip and Setup programs in dist/
```

ORPHIX Client mods (each folder separately, Gradle 9.9+): `gradle build`.
26.4 needs JDK 25; 1.21.11 and 1.20.1 build with JDK 21+.

## Releasing an update

1. Raise the version in `pom.xml` and `LauncherConfig.VERSION` (for example 2.0.1).
2. Commit, then push a tag: `git tag v2.0.1` and `git push origin v2.0.1`.
3. GitHub Actions builds and publishes the release. Installed launchers offer the update at
   startup.

## Publisher

Published by **PapiaGamerzYT**. The Windows files are not code-signed yet; see
[docs/CODE_SIGNING.md](docs/CODE_SIGNING.md).
