#!/usr/bin/env bash
# Installs the app on a virtual Android phone, opens it, and fails if it crashes. Leaves logs and screenshots in $OUT.
#   smoke.sh <apk> [<older apk to install and open first, to test updating over it>]
# TESTS=1 first runs the tests in app/src/androidTest, on made-up data.
# The two APKs must be signed with the same key.
set -euo pipefail
APK=$1; OLD=${2:-}; OUT=${OUT:-smoke-out}; PKG=com.mattlabs.planlab
IMG="system-images;android-35;google_apis;x86_64"
SDK=${ANDROID_HOME:?}
export PATH="$SDK/cmdline-tools/latest/bin:$SDK/emulator:$SDK/platform-tools:$PATH"
# avdmanager and the emulator look in different places on GitHub's runners unless told.
export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p "$OUT" "$ANDROID_AVD_HOME"
sudo chmod a+rw /dev/kvm
yes | sdkmanager --licenses >/dev/null || true
sdkmanager emulator platform-tools "$IMG" >/dev/null
echo no | avdmanager create avd -n smoke -k "$IMG" --force >/dev/null
emulator -avd smoke -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect >"$OUT/emulator.txt" 2>&1 &
trap 'adb emu kill >/dev/null 2>&1 || true' EXIT
timeout 180 adb wait-for-device || { cat "$OUT/emulator.txt"; echo "::error::the virtual phone did not start"; exit 1; }
timeout 300 bash -c 'until [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d "\r")" = 1 ]; do sleep 3; done'
adb shell input keyevent 82

open_app() { # $1 names the screenshot
  adb shell am start -W -n $PKG/.ui.MainActivity
  sleep 12
  adb exec-out screencap -p >"$OUT/$1.png"
}
adb logcat -c
if [ "${TESTS:-}" = 1 ]; then
  adb shell svc power stayon true; adb shell wm dismiss-keyguard
  ./gradlew --no-daemon connectedDebugAndroidTest || {
    adb shell dumpsys activity activities | grep -E "ResumedActivity|mCurrentFocus" || true
    adb logcat -d | grep -E "AndroidRuntime|ActivityTaskManager: (START|Displayed)|ANR in|TestRunner" | tail -80 || true
    exit 1
  }
fi
if [ -n "$OLD" ]; then
  adb install -g "$OLD"; open_app before
  adb install -r -g "$APK"; sleep 8   # -r keeps the data, like the app's own updater
else
  adb install -g "$APK"
fi
adb shell am force-stop $PKG
open_app home
# Runs the scheduled sync now, whatever job number WorkManager gave it.
for id in $(adb shell dumpsys jobscheduler | tr -d '\r' | grep -oE "JOB #u0a[0-9]+/[0-9]+: [^ ]+ $PKG/" | sed -E 's#.*/([0-9]+): .*#\1#' | sort -u); do
  adb shell cmd jobscheduler run -f $PKG "$id" || true
done
sleep 10
adb shell dumpsys notification --noredact | grep -A12 "pkg=$PKG" | grep -E 'channel=|android.title=|android.text=' >"$OUT/notifications.txt" || true
adb shell pidof $PKG >"$OUT/pid.txt" || true
# adb sometimes drops the connection halfway through a long log, so the log is read again. A log that can't be read is a failure.
for try in 1 2 3; do
  if adb logcat -d >"$OUT/logcat.txt"; then break; fi
  [ $try -lt 3 ] || { echo "::error::could not read the phone's log"; exit 1; }
  sleep 3
done
grep -E "FATAL EXCEPTION|AndroidRuntime|WM-WorkerWrapper" "$OUT/logcat.txt" | tail -80 || true
cat "$OUT/notifications.txt"
if grep -A3 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "Process: $PKG"; then echo "::error::the app crashed"; exit 1; fi
[ -s "$OUT/pid.txt" ] || { echo "::error::the app is not running"; exit 1; }
