#!/usr/bin/env bash
# Favourite-app check on the Android stick: still installed, enabled, same version, data intact, and it plays.
# The app is named in .personal_info/stick-settings.json ("favourite_app").
# Run from the repo root: bash devices/android-stick/app-check.sh     Exit status 0 only when every check passes.
set -u
ADB="${ADB:-adb}"
S=.personal_info/stick-settings.json
setting() { sed -n "s/.*\"$1\": *\"\([^\"]*\)\".*/\1/p" "$S" 2>/dev/null | head -1; }
if [ -z "${STICK:-}" ]; then
  host="$(setting host)"; [ -n "$host" ] || { echo "set STICK=<ip>:5555 or see .personal_info/README.md" >&2; exit 2; }
  STICK="$host:5555"
fi
pkg="$(setting package)"; [ -n "$pkg" ] || { echo "set favourite_app.package in $S" >&2; exit 2; }
version="$(setting version)"
data_file="$(setting data_file)"
installed="$(setting app_first_install)"
export MSYS_NO_PATHCONV=1
D() { "$ADB" -s "$STICK" shell "$@" 2>/dev/null | tr -d '\r'; }
ok=0; bad=0
chk() { if printf '%s' "$3" | grep -qE -- "$2"; then echo "PASS  $1"; ok=$((ok+1)); else echo "FAIL  $1 (got: $(printf '%s' "$3" | tr '\n' ' ' | cut -c1-140))"; bad=$((bad+1)); fi; }
chk "app installed and enabled" "^package:$pkg\$" "$(D pm list packages -e "$pkg")"
[ -n "$version" ] && chk "same version ($version)" "versionName=$version" "$(D dumpsys package "$pkg" | grep -m1 versionName)"
[ -n "$data_file" ] && chk "settings file still there ($data_file)" "$data_file" "$(D ls "/sdcard/Android/data/$pkg/files")"
# Its private data cannot be read by the shell; it is only touched by a clear or an uninstall, so check the app was
# neither: the data folder's creation stays at the first install.
[ -n "$installed" ] && chk "app data not cleared or reinstalled" "firstInstallTime=$installed" "$(D dumpsys package "$pkg" | grep -m1 firstInstallTime)"
D "am force-stop $pkg; logcat -c" >/dev/null
D "monkey -p $pkg -c android.intent.category.LEANBACK_LAUNCHER 1" >/dev/null
sleep 15
chk "app opens" "$pkg" "$(D dumpsys activity activities | grep -m1 mResumedActivity)"
D "input keyevent DPAD_CENTER" >/dev/null
sleep 15
chk "video plays (decoder started)" "onVideoSizeChanged|OmxVideoDecoder|amlogic.avc" "$(D logcat -d | grep -E 'onVideoSizeChanged|OmxVideoDecoder|OMX.amlogic' | tail -3)"
crash="$(D logcat -d | grep -E "FATAL EXCEPTION|ANR in $pkg" | head -2)"
chk "no crash" "none" "${crash:-none}"
D "input keyevent HOME" >/dev/null
echo "== app check: $ok passed, $bad failed"
[ "$bad" -eq 0 ]
