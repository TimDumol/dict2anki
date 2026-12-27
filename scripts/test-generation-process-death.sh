#!/usr/bin/env bash
set -euo pipefail

project_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
sdk_root="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
gradle_bin="${GRADLE_BIN:-$project_root/.gradle/gradle-dist/gradle-8.9/bin/gradle}"
adb_bin="$sdk_root/platform-tools/adb"
[[ -x "$adb_bin" ]] || { echo "Set ANDROID_SDK_ROOT to an Android SDK with platform-tools." >&2; exit 1; }
if [[ ! -x "$gradle_bin" ]]; then gradle_bin="$(command -v gradle)"; fi

cd "$project_root"
ANDROID_HOME="$sdk_root" "$gradle_bin" :app:assembleE2e :app:assembleE2eAndroidTest
"$adb_bin" get-state >/dev/null
# Only the isolated test application is installed or stopped. Regular app data is untouched.
"$adb_bin" install -r app/build/outputs/apk/e2e/app-e2e.apk
"$adb_bin" install -r app/build/outputs/apk/androidTest/e2e/app-e2e-androidTest.apk
"$adb_bin" shell am force-stop com.tim.d2a.e2e

run_phase() {
    local phase="$1" method="$2" result
    result="$("$adb_bin" shell am instrument -w \
        -e class "com.tim.d2a.GenerationProcessDeathTest#$method" \
        -e queueProcessDeathPhase "$phase" \
        com.tim.d2a.e2e.test/androidx.test.runner.AndroidJUnitRunner)"
    printf '%s\n' "$result"
    [[ "$result" == *"OK (1 test)"* ]] || { echo "Process-death $phase phase failed." >&2; exit 1; }
}

run_phase seed seedBeforeProcessDeath
"$adb_bin" shell am force-stop com.tim.d2a.e2e
run_phase recover recoverAfterProcessDeath
printf 'Queue, uncertain request, and saved text survived a process stop and fresh launch.\n'
