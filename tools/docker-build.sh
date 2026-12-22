#!/usr/bin/env bash
# Run Gradle for this repository inside Docker, so this computer needs no JDK or Android SDK.
# Most people want scripts/build.sh, which picks the signing key for each device; this is the engine under it.
#
# Usage: [KEY_DIR=<folder holding debug.keystore>] tools/docker-build.sh [gradle task ...]
#   KEY_DIR=~/.android_launchers/keys/android-tv tools/docker-build.sh :launcher-android-tv:assembleRelease
#   tools/docker-build.sh testReleaseUnitTest lintRelease     (every module, Docker's own key)
# The APKs land in <module>/build/outputs/apk/release/. Guide: tools/docker-build.md
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TASKS=("$@")
[ ${#TASKS[@]} -gt 0 ] || TASKS=(assembleRelease)
IMAGE="${IMAGE:-android_launchers-android-build}"
GRADLE_VOLUME="${GRADLE_VOLUME:-android_launchers-gradle}"
KEY_DIR="${KEY_DIR:-${HOST_KEY_DIR:-}}"
command -v docker >/dev/null || { echo "ERROR: docker is not installed or not on PATH." >&2; exit 1; }

KEY_ARGS=()
ANDROID_HOME_IN="/gradle/.android"
if [ -n "$KEY_DIR" ]; then
  # An absolute folder that holds the key, or the build signs with a new key and cannot update the app on the TV.
  case "$KEY_DIR" in
    /*|[A-Za-z]:[\\/]*) ;;
    *) echo "ERROR: KEY_DIR=$KEY_DIR is not an absolute path ('~' in quotes is not expanded)." >&2; exit 1 ;;
  esac
  [ -f "$KEY_DIR/debug.keystore" ] || { echo "ERROR: no debug.keystore in $KEY_DIR (docs/signing.md)." >&2; exit 1; }
  KEY_ARGS=(-v "$KEY_DIR:/key")
  ANDROID_HOME_IN=/key
fi

PLATFORM=linux/amd64   # the Linux AAPT2 is published for x86-64 only
if ! docker image inspect "$IMAGE" >/dev/null 2>&1; then
  echo "Building the $IMAGE image once (JDK 17, Android SDK 34, build-tools 34.0.0; a few minutes)..."
  docker build --platform "$PLATFORM" -t "$IMAGE" "$ROOT/tools/docker"
fi

SRC="$ROOT"
USER_ARGS=()
case "$(uname -s)" in
  MINGW* | MSYS* | CYGWIN*) export MSYS_NO_PATHCONV=1; SRC="$(cd "$ROOT" && pwd -W)" ;;
  *) USER_ARGS=(--user "$(id -u):$(id -g)") ;;   # so the build output is not owned by root
esac
docker run --rm --platform "$PLATFORM" ${USER_ARGS[@]+"${USER_ARGS[@]}"} ${KEY_ARGS[@]+"${KEY_ARGS[@]}"} \
  -v "$SRC:/repo" -v "$GRADLE_VOLUME:/gradle" -w /repo -e ANDROID_USER_HOME="$ANDROID_HOME_IN" \
  "$IMAGE" sh ./gradlew --no-daemon --console=plain "${TASKS[@]}"

for apk in "$ROOT"/*/build/outputs/apk/*/*.apk; do
  [ -f "$apk" ] && echo "APK: ${apk#"$ROOT"/} ($(wc -c < "$apk" | tr -d ' ') B)"
done
exit 0
