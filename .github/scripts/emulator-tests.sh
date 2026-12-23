#!/usr/bin/env bash
# Runs inside the emulator step. Installs the fake Instagram and runs the on-device tests.
set -uo pipefail
adb shell settings put system screen_off_timeout 1800000
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb logcat -c
for attempt in 1 2 3; do
  ./gradlew --stacktrace :testapps:fake-instagram:installDebug :app:connectedDebugAndroidTest 2>&1 | tee gradle.log
  status=${PIPESTATUS[0]}
  # Retry only failed dependency downloads: the package repository sometimes rate limits CI.
  { [ "$status" -ne 0 ] && grep -qE "Could not (resolve|GET)" gradle.log; } || break
  sleep $((attempt * 60))
done
python3 .github/scripts/report.py gradle.log
if [ "$status" -ne 0 ]; then
  adb logcat -d -s 'ReelGuard:*' 'AndroidRuntime:E' 'TestRunner:*' > logcat.txt || true
  python3 - <<'PY'
text = open('logcat.txt', errors='replace').read()[-3500:]
print('::error title=logcat::' + text.replace('%', '%25').replace('\r', '').replace('\n', '%0A'))
PY
fi
# Screenshots for visual review, from a second run on a fresh install.
adb uninstall com.reelguard.app > /dev/null 2>&1 || true
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.reelguard.app.ScreenshotTour \
  -Pandroid.testInstrumentationRunnerArguments.screenshots=true 2>&1 | tee tour.log
tour=${PIPESTATUS[0]}
adb pull /data/local/tmp/reelguard-shots shots || true
if [ "$tour" -ne 0 ]; then
  python3 .github/scripts/report.py tour.log
fi
exit "$((status || tour))"
