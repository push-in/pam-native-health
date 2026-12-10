#!/bin/sh
# Runs the instrumented tests on the connected device with nothing granted at
# install. Gradle's connectedDebugAndroidTest installs with -g, which grants
# every runtime permission the test APK declares, health ones included, so the
# Health Connect screen would close at once; and a test cannot revoke a grant,
# because the platform kills the app's process (here, the instrumentation)
# after a revoke (push-in/pam-team#399).
#
# Expects the APK from `assembleDebugAndroidTest`.
set -eu

apk=android/build/outputs/apk/androidTest/debug/pam-native-health-android-debug-androidTest.apk
package=dev.pam.health.test
runner=androidx.test.runner.AndroidJUnitRunner

[ -f "$apk" ] || { echo "missing $apk: run assembleDebugAndroidTest first" >&2; exit 1; }

adb wait-for-device
adb uninstall "$package" >/dev/null 2>&1 || true
adb install -t "$apk"
adb logcat -c

out=$(adb shell am instrument -w "$package/$runner" | tr -d '\r')
printf '%s\n' "$out"

# am instrument exits 0 even when tests fail or the process crashes.
if printf '%s\n' "$out" | grep -Eq '^OK \([1-9][0-9]* tests?\)$'; then
  exit 0
fi
echo "::group::logcat (test runner, Health Connect, crashes)"
adb logcat -d -v time | grep -E 'TestRunner|AndroidRuntime|HealthConnect|healthconnect|PermissionsActivity|ActivityTaskManager|ActivityManager: Killing' || true
echo "::endgroup::"
exit 1
