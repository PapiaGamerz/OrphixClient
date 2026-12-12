# Orphix Client — Minecraft Launcher (Java Edition)

A full-featured Minecraft launcher built with **Java 17 + JavaFX**.

## Requirements

| Tool | Version |
|------|---------|
| JDK  | 17+     |
| Maven | 3.8+   |

Download JDK 17: https://adoptium.net

## Build & Run

```bash
# Clone / extract project
cd PapiaClient

# Run directly (downloads deps automatically)
mvn javafx:run

# OR build a fat JAR
mvn package
java -jar target/PapiaClient-2.0.0-shaded.jar
```

## Project Structure

```
PapiaClient/
├── pom.xml
└── src/main/java/com/papia/
    ├── Main.java                    ← Entry point
    ├── model/
    │   ├── Profile.java             ← Profile data model
    │   └── Settings.java            ← Launcher settings
    ├── manager/
    │   ├── ProfileManager.java      ← Profile CRUD + file system
    │   ├── JavaManager.java         ← Java 17 auto-detect/download
    │   └── LaunchManager.java       ← Download & launch Minecraft
    ├── util/
    │   └── HttpUtil.java            ← HTTP download helper
    └── ui/
        ├── SplashScreen.java        ← Loading screen
        ├── MainWindow.java          ← Sidebar + page switcher
        └── pages/
            ├── BasePage.java        ← Shared helpers
            ├── HomePage.java        ← Hero + play button + stats
            ├── ProfilesPage.java    ← Profile cards + create/edit modal
            ├── ModsPage.java        ← Mod manager per profile
            ├── ConsolePage.java     ← Game log output
            ├── SettingsPage.java    ← RAM, resolution, JVM args
            └── AccountPage.java     ← Offline / Microsoft auth
```

## Data Location

All launcher data is stored in:
- **Windows:** `C:\Users\<you>\.papia-client\`
- **Linux/macOS:** `~/.papia-client/`

```
~/.papia-client/
├── profiles/
│   ├── Survival/
│   │   ├── profile.json
│   │   ├── mods/          ← .jar mods go here
│   │   └── game/          ← Minecraft game dir (saves, config, etc.)
│   └── PvP/
│       └── ...
├── assets/                ← Shared Minecraft assets
├── libraries/             ← Shared libraries
├── versions/              ← Version JARs and JSONs
├── runtime/               ← Auto-downloaded Java JRE
└── settings.json
```

## Features

- ✅ Profile system (create, edit, delete, duplicate)
- ✅ Minecraft version selector (Release + Snapshots)
- ✅ Fabric mod loader support per profile
- ✅ Mod manager (.jar files per profile)
- ✅ Isolated game directory per profile
- ✅ Auto Java 17 download (if not installed)
- ✅ Offline mode launch
- ✅ RAM & JVM settings
- ✅ Console/log viewer
- ✅ Dark theme UI (JavaFX)
