#!/bin/bash
set -euo pipefail

project_root="$(cd "$(dirname "$0")/.." && pwd)"
sdk_root="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
adb="$sdk_root/platform-tools/adb"
serial="${1:-emulator-5554}"
output="$project_root/build/emulator-audit"
runner="ru.homebooks.library.testbed.test/androidx.test.runner.AndroidJUnitRunner"

case "$serial" in
    emulator-*) ;;
    *) echo "Specify an emulator serial, for example emulator-5554." >&2; exit 2 ;;
esac
if [[ -z "${JAVA_HOME:-}" && -d '/Applications/Android Studio.app/Contents/jbr/Contents/Home' ]]; then
    export JAVA_HOME='/Applications/Android Studio.app/Contents/jbr/Contents/Home'
fi
"$adb" -s "$serial" get-state
mkdir -p "$output"
cd "$project_root"
./gradlew --offline assembleQa assembleQaAndroidTest
"$adb" -s "$serial" install -r -t build/outputs/apk/qa/android-app-qa.apk
"$adb" -s "$serial" install -r -t build/outputs/apk/androidTest/qa/android-app-qa-androidTest.apk
"$adb" -s "$serial" shell pm grant ru.homebooks.library.testbed android.permission.CAMERA
"$adb" -s "$serial" logcat -c
"$adb" -s "$serial" shell am instrument -r -w -e disableAnalytics true "$runner" | tee "$output/instrumentation.txt"
"$adb" -s "$serial" logcat -d > "$output/logcat.txt"
"$adb" -s "$serial" exec-out run-as ru.homebooks.library.testbed tar -cf - -C cache style-audit > "$output/style-audit.tar"
tar -xf "$output/style-audit.tar" -C "$output"
if ! rg -q 'OK \([0-9]+ tests?\)' "$output/instrumentation.txt"; then
    echo "Instrumentation did not pass. See $output/instrumentation.txt" >&2
    exit 1
fi
if command -v ruby >/dev/null; then ruby "$project_root/scripts/emulator-report.rb" "$output"; fi
echo "Reports and screenshots: $output"
