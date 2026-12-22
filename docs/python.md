# Python

Python here is tooling, not a product: an ADB client, scripts that disable and restore packages, a theme pusher and
tests. Nothing is installed as a package; scripts are run as `python tools/<name>.py`.

## Layout

| Path | What |
|---|---|
| `tools/tv.py` | The ADB client (pure Python, `adb-shell`), so no `adb.exe` is needed. `TV_HOST=<ip> python tools/tv.py 'getprop ro.product.model'` |
| `tools/b64push.py`, `tools/check.py`, `tools/recovery.py`, `tools/privacy.py`, `tools/theme_restart.py`, `tools/adb-closed.py` | Helpers the shell scripts call |
| `tools/disable.ps1/.sh`, `restore.ps1/.sh`, `theme.ps1/.sh` | Debloat, undo, push a theme. Each has a safety check built in (Home guard, protected packages) |
| `tools/requirements.txt` | The runtime dependencies (`adb-shell`, `rsa`, `cryptography`), pinned |
| `pyproject.toml` | Project metadata, the `e2e` extra, and `tools/requirements.txt` as the single dependency list |
| `tests/unit/` | Standard-library tests of the project's shape |
| `tests/device/fulltest.py` | The on-TV test: presses keys over ADB, screenshots, reads the screen with OCR |

## Environments

| Environment | For | Where | Create |
|---|---|---|---|
| tools venv | everything in `tools/`, the install script | `tools\venv` | `.\scripts\setup-python.ps1` |
| e2e venv | `tests\device\fulltest.py` (needs Pillow and OCR) | `%LOCALAPPDATA%\android_launchers\e2e-venv` | `.\scripts\setup-python.ps1 -E2E` |

The e2e environment sits outside the repository on purpose: the cloud-sync tool renames files inside a venv in a
synced folder ("Name clash"), which breaks it. `tools\venv` has to stay where the scripts look for it, so if it ever
breaks, delete it and run the setup script again. It is git-ignored.

## Tests

```powershell
python -m unittest discover -s tests/unit -v          # no dependencies, a second or two
& "$env:LOCALAPPDATA\android_launchers\e2e-venv\Scripts\python.exe" tests\device\fulltest.py --dry
```

`tests/unit` checks: Gradle modules and the one `minSdk`; both launchers share the application id and have no
`INTERNET` permission; every device config key exists in the core with the same type; no device-specific value leaked
into the core; theme keys are ones the launcher reads; the Wi-Fi button points at an activity Set Internet declares;
the Python files compile; no leftover upstream name.

`tests/device/fulltest.py` needs both TVs on the network. `--device tv|stick`, `--only <group>`, `--dry` (connect and read
the screen only), `--reboot`, `--reconnect`. Reports go to `reports/` and failure screenshots to `shots/`. It never
presses Wi-Fi OFF, Disconnect or Forget.

## Conventions

- Windows is the main platform. Shell scripts have PowerShell twins where the user-facing flow needs one.
- Python 3.10+; standard library first. A new dependency goes into `tools/requirements.txt` and is pinned.
- Keep scripts runnable from the repository root, and print a clear next step when something is missing (a venv, a
  TV address) rather than a traceback.
