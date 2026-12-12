#!/usr/bin/env bash
# Sunny TV+ check on the MiTV Stick: still installed, enabled, same version, data intact, and Live plays.
# Run from the repo root: bash devices/mitv-stick/sunny-check.sh            Exit status 0 only when every check passes.
set -u
ADB="${ADB:-adb}"
S=.personal_info/stick-settings.json
setting() { sed -n "s/.*\"$1\": *\"\([^\"]*\)\".*/\1/p" "$S" 2>/dev/null | head -1; }
if [ -z "${STICK:-}" ]; then
  host="$(setting host)"; [ -n "$host" ] || { echo "set STICK=<ip>:5555 or see .personal_info/README.md" >&2; exit 2; }
  STICK="$host:5555"
fi
installed="$(setting app_first_install)"
export MSYS_NO_PATHCONV=1
D() { "$ADB" -s "$STICK" shell "$@" 2>/dev/null | tr -d '\r'; }
ok=0; bad=0
chk() { if printf '%s' "$3" | grep -qE -- "$2"; then echo "PASS  $1"; ok=$((ok+1)); else echo "FAIL  $1 (got: $(printf '%s' "$3" | tr '\n' ' ' | cut -c1-140))"; bad=$((bad+1)); fi; }
chk "Sunny TV+ installed and enabled" "^package:com.sunnyplus.tv$" "$(D pm list packages -e com.sunnyplus.tv)"
chk "same version (1.2.100)" "versionName=1.2.100" "$(D dumpsys package com.sunnyplus.tv | grep -m1 versionName)"
chk "settings file still there (cfg.txt)" "cfg.txt" "$(D ls /sdcard/Android/data/com.sunnyplus.tv/files)"
# Its private data (favourites, history) cannot be read by the shell; it is only touched by a clear or an uninstall, so
# check the app was neither: the data folder's creation stays at the first install.
[ -n "$installed" ] && chk "app data not cleared or reinstalled" "firstInstallTime=$installed" "$(D dumpsys package com.sunnyplus.tv | grep -m1 firstInstallTime)"
D "am force-stop com.sunnyplus.tv; logcat -c" >/dev/null
D "monkey -p com.sunnyplus.tv -c android.intent.category.LEANBACK_LAUNCHER 1" >/dev/null
sleep 15
chk "Sunny TV+ opens" "com.sunnyplus.tv" "$(D dumpsys activity activities | grep -m1 mResumedActivity)"
D "input keyevent DPAD_CENTER" >/dev/null
sleep 15
chk "Live plays (video decoder started)" "onVideoSizeChanged|OmxVideoDecoder|amlogic.avc" "$(D logcat -d | grep -E 'onVideoSizeChanged|OmxVideoDecoder|OMX.amlogic' | tail -3)"
crash="$(D logcat -d | grep -E 'FATAL EXCEPTION|ANR in com.sunnyplus' | head -2)"
chk "no crash" "none" "${crash:-none}"
D "input keyevent HOME" >/dev/null
echo "== Sunny TV+: $ok passed, $bad failed"
[ "$bad" -eq 0 ]
