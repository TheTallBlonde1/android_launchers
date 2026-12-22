# Android TV

Android TV 9, Wi-Fi. App: `launcher-android-tv`. Signing key: `keys\android-tv`. The package lists and HDMI input ids
are for Sony BRAVIA firmware; other TVs need their own.

| File | What |
|---|---|
| `theme.json` | The runtime theme (layout, glow, background, hidden apps). Push it with your own settings: `.\scripts\push-settings.ps1 -Device android-tv` |
| `batch1.txt` … `batch8.txt` | The packages disabled, in the order they were applied. Each batch was applied, checked and rebooted before the next |
| `applied-debloat.txt` | The same list in one file |
| `restore.ps1` | Undoes everything: re-enables batches 8 to 1, puts the voice settings and the stock Google launcher back |

Your device's own dumps (the disabled-package baseline the on-device test compares against) stay in
`.personal_info/android-tv/`.

Home screen: three tiles that switch straight to an HDMI input (HDMI 1, 2 and 4; name them in `.personal_info/tv-settings.json`), plus Wi-Fi, VPN, speaker (TV speakers or soundbar) and settings buttons. The tiles and the
remote's Google Play and Netflix buttons are in `launcher-android-tv/src/main/res/values/config.xml`.
