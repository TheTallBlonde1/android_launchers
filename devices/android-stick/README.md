# Android stick

Android 9. App: `launcher-android-stick`. Signing key: `keys\android-stick`.

| File | What |
|---|---|
| `batch2.txt`, `batch3.txt` | Packages disabled. Keep the list of your own apps in `.personal_info/android-stick/batch1.txt` |
| `restore.ps1` | Re-enables the batches and puts the earlier launcher theme back |
| `app-check.sh` | Checks that your favourite app is untouched: installed, version, config present, data never cleared, opens, plays, no crash |

Your device's own dumps (the disabled-package baseline) stay in `.personal_info/android-stick/`.

Home screen: no HDMI tiles and no speaker button. The tile and the remote button for your favourite app come from
`.personal_info/stick-settings.json` (`launcher.input_tiles`, `launcher.app_keys`, `favourite_app`).
