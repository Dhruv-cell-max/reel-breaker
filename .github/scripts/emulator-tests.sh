#!/usr/bin/env bash
# Runs inside the emulator step. Installs the fake Instagram and runs the on-device tests.
set -uo pipefail
adb shell settings put system screen_off_timeout 1800000
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb logcat -c
./gradlew --stacktrace :testapps:fake-instagram:installDebug :app:connectedDebugAndroidTest 2>&1 | tee gradle.log
status=${PIPESTATUS[0]}
python3 .github/scripts/report.py gradle.log
if [ "$status" -ne 0 ]; then
  adb logcat -d -s 'ReelGuard:*' 'AndroidRuntime:E' 'TestRunner:*' > logcat.txt || true
  python3 - <<'PY'
text = open('logcat.txt', errors='replace').read()[-3500:]
print('::error title=logcat::' + text.replace('%', '%25').replace('\r', '').replace('\n', '%0A'))
PY
fi
exit "$status"
