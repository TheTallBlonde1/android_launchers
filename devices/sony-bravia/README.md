# Sony BRAVIA 4K GB

Android TV 9, build `PTT1.190515.001.S54`, Wi-Fi. App: `launcher-sony`. Signing key: `keys\sony`.

| File | What |
|---|---|
| `theme.json` | The runtime theme (layout, glow, background, hidden apps). Push it with your own settings: `.\scripts\push-settings.ps1 -Device sony` |
| `batch1.txt` … `batch8.txt` | The packages disabled, in the order they were applied. Each batch was applied, checked and rebooted before the next |
| `applied-debloat.txt` | The same list in one file |
| `baseline-disabled.txt` | The set of disabled packages the on-device test compares against (delete it to take a new baseline after a deliberate change) |
| `disabled-before-reboot.txt`, `disabled-after-reboot.txt` | Proof the disabled set survived a cold reboot |
| `restore.ps1` | Undoes everything: re-enables batches 8 to 1, puts the voice settings and the stock Google launcher back |

Home screen: three tiles that switch straight to an HDMI input (HDMI 1, 2 and 4; name them in `.personal_info/tv-settings.json`), plus Wi-Fi, VPN, speaker (TV speakers or soundbar) and settings buttons. The tiles and the
remote's Google Play and Netflix buttons are in `launcher-sony/src/main/res/values/config.xml`.
