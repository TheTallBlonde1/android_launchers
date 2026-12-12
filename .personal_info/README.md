# Personal settings

Everything about your own home (TV addresses, names, paths) lives in this folder. Git ignores it, apart from this
README and the `*.example.json` templates.

## Set up

```powershell
Copy-Item .personal_info\tv-settings.example.json    .personal_info\tv-settings.json
Copy-Item .personal_info\stick-settings.example.json .personal_info\stick-settings.json
```

Edit the copies. `tv-settings.json` is used for `-Device sony`, `stick-settings.json` for `-Device mitv`.

| Key | What it is |
|---|---|
| `host` | The device's IP address on your network |
| `adb_port` | ADB port, normally 5555 |
| `adb_path` | Path to your `adb`, used by the stick restore script and the device tests; empty for the default |
| `launcher` | Launcher settings pushed to the device as `config.json` (any key in [docs/themes.md](../docs/themes.md)), merged over `devices/<device>/theme.json` |
| `launcher.input_tiles` | HDMI tiles: `Label\|input id\|#colour\|glyph\|caption` |
| `removed_packages` | Apps you uninstalled, which the device test checks are still gone |
| `app_first_install` | Stick only: `firstInstallTime` date that `sunny-check.sh` expects; empty to skip |

## Use

```powershell
.\scripts\install-launcher.ps1 -Device sony    # installs, then pushes your settings
.\scripts\push-settings.ps1 -Device sony       # settings only
```

`-TvHost` or `$env:TV_HOST` still override `host`.

Never commit anything else from this folder. Check with `git status --ignored .personal_info`.
