# CLAUDE.md

Guidance for Claude Code (and any other coding agent: `GEMINI.md` and `.github/copilot-instructions.md` point here or
repeat this) working in this repository. Read [README.md](README.md) first, then
[docs/architecture.md](docs/architecture.md).

## Layout in one breath

`launcher-core` (Android library: all launcher code) + `launcher-android-tv` and `launcher-android-stick` (thin apps that override
`res/values/config.xml`) + `set-internet` (separate Wi-Fi/Ethernet app, `tv` and `phone` flavours) + `tools/` (Python
ADB scripts) + `devices/` (per-device debloat lists, restore scripts, themes) + `tests/` (`unit` runs anywhere, `device`
needs the TVs).

## Commands

```powershell
.\scripts\build.ps1 -Check                       # tests + lint + build, all three apps (Docker Desktop running)
.\scripts\build.ps1 -Target android-tv                 # android-tv | android-stick | internet | all
.\scripts\install-launcher.ps1 -Device android-tv -TvHost <ip>
python -m unittest discover -s tests/unit        # project checks, standard library only
.\scripts\setup-python.ps1                       # create tools\venv (add -E2E for the on-device test environment)
```

## Rules

- **Change shared behaviour in `launcher-core`, change a device's defaults in its own `config.xml`.** Never copy a
  class between modules. A key set in a device's `config.xml` must already exist in the core's `config.xml`;
  `tests/unit` fails on a typo.
- **Never change `applicationId` (`com.gathin.tvhome`, `com.gathin.tvwifi`) or the Java package `com.gathin.tvhome`.**
  The TVs store them: Home setting, accessibility helpers, saved settings. Changing them orphans all three.
- **Each device keeps its own signing key** (`~/.android_launchers/keys/<android-tv|android-stick>`). Build with `scripts/build.ps1`,
  which picks it. A build signed with another key cannot update the installed app.
- **The launcher has no `INTERNET` permission**, `minSdk` is 26 (set once in `gradle/android-common.gradle`), and a new
  behaviour is off by default.
- **Disable, never uninstall** system packages: `pm disable-user --user 0`, one package per call, with every step
  undoable by `tools/restore.*` or `devices/<device>/restore.ps1`. Back up into `backup/` first. The safety rules in
  [PROMPT.md](PROMPT.md) (Home guard, protected packages, no factory packages) are not negotiable.
- **Never press Wi-Fi OFF, Disconnect or Forget** on a device driven over ADB: it cuts the connection.
- **Keep identifiers out of anything shared.** `backup/`, `shots/`, `reports/` and `tools/adbkey/` are git-ignored; the
  TVs' IP addresses and names live only in `.personal_info/` (see its README).
- Write scripts and helper files with the editor tools, not shell heredocs: backslashes in Windows paths get
  interpreted (`\a`, `\b`) and corrupt the file.
- This project lives in a cloud-synced folder that has restored old versions of files and removed folders before. After
  a large change, check that the files you wrote still have your content.

## Before saying a change is done

Run the two commands under "Commands" (`unittest` and `build.ps1 -Check`). For a change to what the user sees, check it
on the real TV (`tests/device/fulltest.py`, see docs/python.md) and say which device and what was or was not run. Do not
claim on-device behaviour from a build alone.

## Commit style

`area: what changed` in plain words (`launcher-core: ...`, `devices: ...`, `tools: ...`, `docs: ...`), one topic per commit.
