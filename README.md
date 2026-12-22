# android_launchers

Home-screen launchers for two Android TV devices, plus the tooling to build, install, debloat and test them:

| Device | Module | Look |
|---|---|---|
| Android TV (Android TV 9) | `launcher-android-tv` | Three big HDMI tiles (names are yours to set), Wi-Fi, VPN, speaker and settings buttons |
| Android stick (Android 9) | `launcher-android-stick` | Tiles for the apps you choose |

Both run the same launcher code (`launcher-core`) and differ only in their defaults. The network screen both open is a
separate small app, Set Internet (`set-internet`, Wi-Fi and Ethernet), so the launcher itself needs no network,
Wi-Fi-change or location permissions. The same app also builds for phones ([docs/set-internet.md](docs/set-internet.md)).

```
android_launchers/
├─ launcher-core/     shared launcher: all code, layouts, drawables, unit tests (Android library)
├─ launcher-android-tv/      Android TV app: config.xml overrides only
├─ launcher-android-stick/     Android stick app: config.xml overrides only
├─ set-internet/      Set Internet: the Wi-Fi and Ethernet screen, TV and phone builds (com.gathin.tvwifi)
├─ gradle/            version catalog, shared build logic, wrapper
├─ scripts/           build.ps1, install-launcher.ps1, setup-python.ps1
├─ tools/             Python ADB client and device scripts (disable, restore, theme, check)
├─ devices/           per-device: debloat lists, restore script, theme, baseline of disabled packages
├─ tests/             unit/ (Python, runs anywhere)   device/ (on-TV test with OCR)
└─ docs/              architecture, signing, Python, launcher settings, themes, troubleshooting
```

## Quick start (Windows)

```powershell
.\scripts\build.ps1 -Check                  # build everything with tests and lint; Docker Desktop must be running
.\scripts\build.ps1 -Target android-tv            # one of: android-tv, android-stick, internet, all
.\scripts\install-launcher.ps1 -Device android-tv      # address from .personal_info (below)
python -m unittest discover -s tests/unit   # project checks, standard library only
```

APKs: `launcher-android-tv\build\outputs\apk\release\launcher-android-tv-release.apk`, `launcher-android-stick\...\launcher-android-stick-release.apk`,
`set-internet\...\tv\release\set-internet-tv-release.apk` (and `...phone...` for phones). No JDK or Android SDK is needed on this computer; the build runs in Docker.

First time on a new computer: `.\scripts\setup-python.ps1`, and copy the two signing keys to
`~\.android_launchers\keys\` (see [docs/signing.md](docs/signing.md)).

## Your own settings

Addresses and names never go in the repository. Copy the templates and edit the copies, which git ignores
([details](.personal_info/README.md)):

```powershell
Copy-Item .personal_info\tv-settings.example.json    .personal_info\tv-settings.json
Copy-Item .personal_info\stick-settings.example.json .personal_info\stick-settings.json
```

## Documentation

| | |
|---|---|
| [docs/architecture.md](docs/architecture.md) | How the modules fit, how a setting reaches the screen, how to add a device |
| [docs/signing.md](docs/signing.md) | Why each device has its own key, and how not to lose it |
| [docs/python.md](docs/python.md) | The Python tools, environments and tests |
| [docs/launcher.md](docs/launcher.md), [docs/themes.md](docs/themes.md) | Launcher settings and every theme key |
| [docs/restore.md](docs/restore.md), [docs/TROUBLESHOOTING.md](docs/TROUBLESHOOTING.md) | Undoing changes; when a TV misbehaves |
| [devices/android-tv](devices/android-tv/README.md), [devices/android-stick](devices/android-stick/README.md) | Per-device notes |
| [PROMPT.md](PROMPT.md) | The safety rules and procedure for debloating a TV with an AI agent |

## Origin

Started from the MIT-licensed upstream project that this repository was forked from (see [LICENSE](LICENSE)), then
cut down to these two devices and restructured into the modules above.
