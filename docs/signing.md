# Signing keys

Android only installs an update when it is signed with the same key as the app already on the TV. If the key is
different, `adb install -r` fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, and the only way forward is to uninstall the
app, which loses its settings. So the keys matter more than they look.

The apps are sideloaded, never published, and signed with an Android **debug key** (`debug.keystore`).

| Device | Key folder | Certificate SHA-256 |
|---|---|---|
| Sony BRAVIA (and Set Internet, both builds) | `~\.android_launchers\keys\sony\debug.keystore` | `344f2932…e40982` |
| MiTV Stick | `~\.android_launchers\keys\mitv\debug.keystore` | `89436942…88ef99` |

`scripts/build.ps1` mounts the right folder into the Docker build, and `tools/docker-build.ps1` refuses to run with a
folder that has no `debug.keystore` (a missing key would make Gradle silently create a new one, which cannot update
anything).

## Back them up

The keys are not in this repository, and cannot be rebuilt. Copy `~\.android_launchers\keys\` somewhere safe (a
password manager attachment or an encrypted drive). Before this layout existed the Sony's key lived only in a Docker
volume, which is easy to lose; it was copied out on 2026-11-17.

## Check which key an APK has

```powershell
docker run --rm -v "${PWD}:/repo" android_launchers-android-build sh -c 'apksigner verify --print-certs /repo/launcher-sony/build/outputs/apk/release/launcher-sony-release.apk | grep SHA-256'
```

(`apksigner` is under `/opt/android-sdk/build-tools/34.0.0/` in that image.) Compare the output with the table above.

## Making a key for a new device

```powershell
$d = "$HOME\.android_launchers\keys\mydevice"; New-Item -ItemType Directory $d
docker run --rm -v "${d}:/key" android_launchers-android-build keytool -genkeypair -keystore /key/debug.keystore `
  -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 `
  -dname "CN=Android Debug,O=Android,C=US"
```
