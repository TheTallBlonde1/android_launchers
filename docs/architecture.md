# Architecture

## Modules

| Module | Type | Contains |
|---|---|---|
| `launcher-core` | Android library, namespace `com.gathin.tvhome` | Every class, layout, drawable and string of the launcher; `res/values/config.xml` with the shared defaults; the manifest with all components and permissions; the JVM unit tests (`src/test`) |
| `launcher-android-tv` | Application, id `com.gathin.tvhome` | `res/values/config.xml` with the TV's tiles, hidden apps, remote keys, speaker button; an empty manifest |
| `launcher-android-stick` | Application, id `com.gathin.tvhome` | `res/values/config.xml` with the stick's defaults; an empty manifest |
| `set-internet` | Application, id `com.gathin.tvwifi`, flavours `tv` and `phone` | Set Internet, once `wifi-app`: the Wi-Fi and Ethernet screen (scan, connect, forget, details, speed test), with a TV layout and a one-column phone layout ([set-internet.md](set-internet.md)). Separate so the launcher needs no Wi-Fi-change or location permissions |

The two launcher apps are deliberately empty shells. A device is "the core plus a few resource overrides", so a bug
fixed or a feature added in `launcher-core` reaches both TVs with no copying.

## How a setting reaches the screen

```
launcher-core/.../config.xml         shared defaults             (build time)
  └─ overridden by launcher-<device>/.../config.xml              (build time, Android's resource merge)
       └─ overlaid by config.json pushed to the TV               (run time, tools/theme.ps1, optional)
            └─ overlaid by choices made in Launcher settings     (run time, on the TV)
```

Each layer only needs the keys it changes. Android's resource merger lets an app's `values/config.xml` replace a
library's item of the same name, so a device file lists differences only. `tests/unit` checks that every key in a
device file exists in the core with the same kind of value, because a typo there would otherwise do nothing, silently.

`background_color` and a few other keys exist only in the JSON layer (see [themes.md](themes.md)); the TV's are in
`devices/android-tv/theme.json`.

## Identity that must not change

| What | Why |
|---|---|
| `applicationId` `com.gathin.tvhome` (both launchers) | The TV's Home setting, saved launcher settings and the `adb` commands in `devices/*` use it |
| Java package `com.gathin.tvhome` | Component names such as `com.gathin.tvhome/.HomeKeyService` are stored in the TV's accessibility settings |
| `applicationId` `com.gathin.tvwifi` (and `.WifiActivity`) | The launcher's `wifi_app` setting names it; kept when the module became `set-internet` |
| The signing key per device | See [signing.md](signing.md) |

The app modules use namespaces `com.gathin.tvhome.androidtv` / `.androidstick`. Those only name each module's generated `R` class,
nothing on a TV.

## Adding a device

1. `launcher-<name>/build.gradle`: copy `launcher-android-stick/build.gradle`, change the namespace.
2. `launcher-<name>/src/main/AndroidManifest.xml`: `<manifest />`.
3. `launcher-<name>/src/main/res/values/config.xml`: only the keys that differ from the core.
4. Add `include ':launcher-<name>'` to `settings.gradle`.
5. `devices/<name>/`: debloat lists, `restore.ps1`, and a `baseline-disabled.txt`.
6. Teach `scripts/build.ps1` (the `-Target` list and the key it signs with), `scripts/install-launcher.ps1` (the `-Device`
   list) and `DEVICES` in `tests/unit/test_project_layout.py`.
7. Make its signing key: [signing.md](signing.md).

## Build system

- One Gradle build at the repository root (`settings.gradle`), Gradle 8.9, Android Gradle Plugin 8.5.2, Java 17.
- Versions live in `gradle/libs.versions.toml`. Settings shared by every Android module are in
  `gradle/android-common.gradle` (SDK levels, Java level); release settings shared by every app (R8, resource
  shrinking, signing) in `gradle/android-app.gradle`; R8 rules in `gradle/launcher-proguard.pro`.
- Both launchers share one version (`launcherVersionCode` / `launcherVersionName` in `gradle.properties`); Set Internet
  versions itself.
- Builds run in Docker (`tools/docker/Dockerfile`: JDK 17, Android SDK 34, build-tools 34.0.0), so the PC needs only
  Docker. `scripts/build.ps1` runs it once per signing key.
- VS Code: the Gradle extension needs Java 11+ (this PC's `java` is a Java 8 JRE, which gives "Dependency requires at
  least JVM runtime version 11"). `.vscode/settings.json` (git-ignored) points it at Android Studio's JDK 21; on another
  machine set `java.import.gradle.java.home` to any JDK 17 or 21. There is no Android SDK on this PC, so the editor can
  configure the project but real builds go through Docker. Stop a native Gradle daemon (`gradlew --stop`) before a
  Docker build: both write into the same `build/` folders.
- Lint and unit tests: `scripts/build.ps1 -Check`. The unit tests live in `launcher-core/src/test` and run on the JVM.
