# Building in Docker

`scripts/build.ps1` (which calls `tools/docker-build.ps1`, or `tools/docker-build.sh` on Linux and macOS) runs Gradle
for this repository inside a container with JDK 17, Android SDK 34 and build-tools 34.0.0. This computer needs Docker
and nothing else: no JDK, no Android Studio, no `ANDROID_HOME`. The APKs land where a native build puts them.

## Build

```powershell
.\scripts\build.ps1                       # android-tv, android-stick and internet, each with its own signing key
.\scripts\build.ps1 -Target android-stick -Check   # one app, plus unit tests and lint
```

The engine underneath takes raw Gradle tasks and one key folder:

```powershell
tools\docker-build.ps1 -Tasks :launcher-android-tv:assembleRelease -KeyDir $HOME\.android_launchers\keys\android-tv
```

```bash
KEY_DIR=~/.android_launchers/keys/android-tv tools/docker-build.sh :launcher-android-tv:assembleRelease
```

The first run builds the image from `tools/docker/Dockerfile` (a few minutes, about 1.5 GB) and Gradle downloads its
distribution into the `android_launchers-gradle` volume; later builds reuse both. On Linux and macOS the container
runs as your user, so the build output is not owned by root.

| Variable | Default | What it changes |
|---|---|---|
| `IMAGE` | `android_launchers-android-build` | The image name |
| `GRADLE_VOLUME` | `android_launchers-gradle` | The Docker volume that keeps Gradle's caches |
| `KEY_DIR` / `-KeyDir` (`HOST_KEY_DIR`) | none: the key kept in the volume | Folder holding `debug.keystore` to sign with. `scripts/build.ps1` always sets it |

## On an Apple Silicon Mac or another ARM computer

The Linux AAPT2 that the Android Gradle plugin downloads is built for x86-64 only, so the scripts build and run the image
as `linux/amd64` whatever the computer is; Docker Desktop runs it under Rosetta (turn on "Use Rosetta for x86_64/amd64
emulation" in its settings) or QEMU, and Colima needs `colima start --vm-type vz --vz-rosetta`. If an older copy of the
script left an arm64 image behind, remove it once: `docker image rm android_launchers-android-build`.

## Install

```powershell
.\scripts\install-launcher.ps1 -Device android-tv -TvHost 192.168.1.50       # builds, then installs; -SkipBuild to reuse the APK
```

## Signing

The release APKs are signed with a debug key, and Android only installs an update signed with the same key as the app on
the TV. See [docs/signing.md](../docs/signing.md) for which key belongs to which device, and why the script refuses a key
folder that has no `debug.keystore`.
