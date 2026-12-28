#!/usr/bin/env bash
set -euo pipefail
[[ "$GITHUB_ACTIONS" == true && "$RUNNER_ENVIRONMENT" == github-hosted ]]
api="${PANDORA_TEST_API:-29}"
[[ "$api" == 29 || "$api" == 35 ]]
image="system-images;android-$api;google_apis;x86_64"
sdkmanager 'platform-tools' 'emulator' "$image" >/dev/null
export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
echo no | avdmanager create avd --force -n pandora-image-editor -k "$image" -d pixel_2 -p "$ANDROID_AVD_HOME/pandora-image-editor.avd"
if [[ ! -s "$ANDROID_AVD_HOME/pandora-image-editor.ini" ]]; then
    ini=$(find "$HOME" "$RUNNER_TEMP" -name pandora-image-editor.ini -type f -print -quit 2>/dev/null || true)
    if [[ -s "$ini" ]]; then cp "$ini" "$ANDROID_AVD_HOME/pandora-image-editor.ini"
    else
        test -s "$ANDROID_AVD_HOME/pandora-image-editor.avd/config.ini"
        printf 'avd.ini.encoding=UTF-8\npath=%s/pandora-image-editor.avd\ntarget=android-%s\n' "$ANDROID_AVD_HOME" "$api" > "$ANDROID_AVD_HOME/pandora-image-editor.ini"
    fi
fi
test -e /dev/kvm
sudo chown "$(id -un)" /dev/kvm
export ANDROID_SERIAL=emulator-5554
"$ANDROID_HOME/emulator/emulator" -avd pandora-image-editor -port 5554 -no-window -no-snapshot -noaudio -no-boot-anim -memory 3072 -gpu swiftshader_indirect -no-metrics > "$RUNNER_TEMP/image-editor-emulator.log" 2>&1 &
emu=$!
dir="$RUNNER_TEMP/image-editor-diagnostics"
mkdir -p "$dir"
cleanup(){
    local status=$?
    trap - EXIT
    set +e
    timeout 15 adb exec-out screencap -p > "$dir/screen.png"
    timeout 20 adb logcat -b all -d > "$dir/logcat.txt"
    timeout 10 adb shell dumpsys activity activities > "$dir/activities.txt"
    kill "$emu" 2>/dev/null || true
    exit "$status"
}
trap cleanup EXIT
adb start-server
for i in {1..90}; do
    if ! kill -0 "$emu" 2>/dev/null; then tail -40 "$RUNNER_TEMP/image-editor-emulator.log"; exit 1; fi
    if [[ "$(adb get-state 2>/dev/null || true)" == device ]]; then break; fi
    sleep 2
done
adb get-state
timeout 160 bash -c 'until [[ "$(adb shell getprop sys.boot_completed | tr -d "\r")" == 1 ]]; do sleep 3; done'
timeout 180 bash -c '
    stable=0; previous=""
    until ((stable >= 6)); do
        current=$(adb shell pidof system_server 2>/dev/null | tr -d "\r" || true)
        if [[ -n "$current" && "$current" == "$previous" ]] && adb shell dumpsys activity activities >/dev/null 2>&1; then
            stable=$((stable+1))
        else
            stable=0
        fi
        previous="$current"
        sleep 5
    done
'
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb install "$PANDORA_APK"
adb install "$PANDORA_TEST_APK"
# Only in the isolated test emulator, permit creating a user-initiated installer session.
if [[ "${PANDORA_TEST_CLASS:-}" == *PandoraPackageRuntimeTest* ]]; then
    adb shell appops set com.mxlfall.pandora REQUEST_INSTALL_PACKAGES allow
fi
args=()
if [[ -n "${PANDORA_TEST_CLASS:-}" ]]; then args=(-e class "$PANDORA_TEST_CLASS"); fi
result=$(adb shell am instrument -w -r "${args[@]}" com.mxlfall.pandora.test/androidx.test.runner.AndroidJUnitRunner 2>&1) || true
printf '%s\n' "$result"
printf '%s\n' "$result" | grep -Eq 'OK \([0-9]+ tests?\)'
printf '\nPandora instrumentation passed on API %s.\n' "$api" >> "$GITHUB_STEP_SUMMARY"
