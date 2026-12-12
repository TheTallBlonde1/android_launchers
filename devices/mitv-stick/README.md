# MiTV Stick

`MiTV-AESP0`, Android 9. App: `launcher-mitv`. Signing key: `keys\mitv` (this PC's `~\.android` key, which the stick's
earlier launcher was signed with).

| File | What |
|---|---|
| `batch1.txt` … `batch3.txt` | Packages disabled (batch 3 notes the apps that were uninstalled) |
| `baseline-disabled.txt` | The disabled set the on-device test compares against |
| `disabled-before-reboot.txt`, `disabled-after-reboot.txt` | Proof the disabled set survived a cold reboot |
| `restore.ps1` | Re-enables batches 2 and 1 and puts the earlier launcher theme back |
| `sunny-check.sh` | Seven checks that Sunny TV+ is untouched: installed, version, config present, data never cleared, opens, plays, no crash |

Home screen: one tile, Sunny TV+ (orange). No HDMI tiles and no speaker button. The remote's Sunny button (keycode 219)
opens the same app. Everything that differs from the Sony is in `launcher-mitv/src/main/res/values/config.xml`; the stick
needs no theme file.

Sunny TV+ is never modified by any step here. It contains two analytics SDKs of its own (Umeng and JiGuang) that cannot be
removed without modifying it.
