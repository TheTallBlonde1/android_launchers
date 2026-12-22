# Copilot instructions for android_launchers

Home-screen launchers for a Android TV and a Android stick (Android TV, minSdk 26), with Python ADB tooling. The full
guide is [CLAUDE.md](../CLAUDE.md); architecture is in [docs/architecture.md](../docs/architecture.md).

## Structure

- `launcher-core`: Android library with all launcher code and the shared defaults (`res/values/config.xml`). Plain Java,
  AndroidX RecyclerView and DynamicAnimation. JVM unit tests in `src/test`.
- `launcher-android-tv`, `launcher-android-stick`: apps that only override `res/values/config.xml` for their device.
- `set-internet` (once `wifi-app`): separate Wi-Fi and Ethernet screen, `tv` and `phone` flavours, so the launcher needs no
  network or location permissions.
- `tools/`: Python ADB client and device scripts. `devices/`: per-device debloat lists and restore scripts.
- `tests/unit` (Python stdlib, runs anywhere), `tests/device` (needs the real TVs).

## When suggesting changes

- Put shared behaviour in `launcher-core`; put device differences in that device's `config.xml`. Never duplicate a class
  between modules, and only override keys that already exist in the core's `config.xml`.
- Do not change application ids (`com.gathin.tvhome`, `com.gathin.tvwifi`) or the Java package `com.gathin.tvhome`: the
  TVs store them.
- No `INTERNET` permission, no network features, analytics, background services or polling in the launcher. New behaviour
  defaults to off. Keep it light: the TVs have about 1 GB of RAM.
- Do not lower `minSdk`. It is set once in `gradle/android-common.gradle`.
- Never suggest `pm uninstall` for system packages; use `pm disable-user --user 0` with a matching undo in `devices/`.
- No secrets or identifiers (signing keys, ADB keys, Wi-Fi names, serials) in code, docs or commits.
- Python: standard library first; dependencies go in `tools/requirements.txt`, pinned. Windows and PowerShell are the main
  platform.

## Verify

```powershell
python -m unittest discover -s tests/unit
.\scripts\build.ps1 -Check        # needs Docker Desktop; builds all three apps with unit tests and lint
```

Commit titles: `area: what changed` (`launcher-core: ...`, `devices: ...`, `tools: ...`, `docs: ...`).
