#!/usr/bin/env bash
# A disposable GitHub-hosted emulator only; never run against a personal phone.
set -euo pipefail
[[ "$GITHUB_ACTIONS" == true && "$RUNNER_ENVIRONMENT" == github-hosted ]]
[[ "$API" == 29 || "$API" == 35 ]]
image="system-images;android-$API;google_apis;x86_64"
sdkmanager 'platform-tools' 'emulator' "$image" >/dev/null
export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
echo no | avdmanager create avd --force -n pandora-selection -k "$image" -d pixel_2 -p "$ANDROID_AVD_HOME/pandora-selection.avd"
if [[ ! -s "$ANDROID_AVD_HOME/pandora-selection.ini" ]]; then
    ini=$(find "$HOME" "$RUNNER_TEMP" -name pandora-selection.ini -type f -print -quit 2>/dev/null || true)
    if [[ -s "$ini" ]]; then cp "$ini" "$ANDROID_AVD_HOME/pandora-selection.ini"
    else
        test -s "$ANDROID_AVD_HOME/pandora-selection.avd/config.ini"
        printf 'avd.ini.encoding=UTF-8\npath=%s/pandora-selection.avd\ntarget=android-%s\n' "$ANDROID_AVD_HOME" "$API" > "$ANDROID_AVD_HOME/pandora-selection.ini"
    fi
fi
test -e /dev/kvm
sudo chown "$(id -un)" /dev/kvm
export ANDROID_SERIAL=emulator-5554
"$ANDROID_HOME/emulator/emulator" -avd pandora-selection -port 5554 -no-window -no-snapshot -noaudio -no-boot-anim -memory 3072 -gpu swiftshader_indirect -no-metrics > "$RUNNER_TEMP/selection-emulator.log" 2>&1 &
emu=$!
dir="$RUNNER_TEMP/selection-diagnostics"
mkdir -p "$dir"
cleanup(){
    local status=$?
    trap - EXIT
    set +e
    timeout 15 adb exec-out screencap -p > "$dir/screen.png"
    timeout 20 adb logcat -b all -d > "$dir/logcat.txt"
    timeout 10 adb shell dumpsys webviewupdate > "$dir/webview.txt"
    timeout 10 adb shell dumpsys activity activities > "$dir/activities.txt"
    adb forward --remove tcp:9222
    kill "$emu" 2>/dev/null || true
    exit "$status"
}
trap cleanup EXIT
adb start-server
for i in {1..90}; do
    if ! kill -0 "$emu" 2>/dev/null; then tail -40 "$RUNNER_TEMP/selection-emulator.log"; exit 1; fi
    if [[ "$(adb get-state 2>/dev/null || true)" == device ]]; then break; fi
    sleep 2
done
adb get-state
timeout 160 bash -c 'until [[ "$(adb shell getprop sys.boot_completed | tr -d "\r")" == 1 ]]; do sleep 3; done'
# sys.boot_completed can be set before the initial system-server/Google
# image setup has settled. Require the same system-server PID for 30 seconds.
# This is emulator preparation, not a retry of product behavior.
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
# Build a separate, self-targeted instrumentation APK solely for test input.
# It runs no activity and injects a real Android MotionEvent stream into the
# foreground Pandora window. Never package it with Pandora or publish it.
fixture=".github/fixtures/selection-input"
input_tmp="$RUNNER_TEMP/selection-input"
tools="$ANDROID_HOME/build-tools/35.0.0"
androidjar="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir -p "$input_tmp/classes" "$input_tmp/dex"
javac -encoding UTF-8 -source 8 -target 8 -classpath "$androidjar" -d "$input_tmp/classes" "$fixture/"*.java
"$tools/d8" --lib "$androidjar" --output "$input_tmp/dex" $(find "$input_tmp/classes" -name '*.class')
"$tools/aapt2" link -I "$androidjar" --manifest "$fixture/AndroidManifest.xml" -o "$input_tmp/unsigned.apk"
(cd "$input_tmp/dex" && zip -q "$input_tmp/unsigned.apk" classes.dex)
"$tools/zipalign" -f 4 "$input_tmp/unsigned.apk" "$input_tmp/aligned.apk"
keytool -genkeypair -keystore "$input_tmp/debug.jks" -storepass android -keypass android -alias fixture -keyalg RSA -keysize 2048 -validity 30 -dname CN=PandoraSelectionTest >/dev/null 2>&1
"$tools/apksigner" sign --ks "$input_tmp/debug.jks" --ks-key-alias fixture --ks-pass pass:android --key-pass pass:android --out "$input_tmp/fixture.apk" "$input_tmp/aligned.apk"
adb install "$input_tmp/fixture.apk"
pkg=com.mxlfall.pandora
if [[ "$API" == 29 ]]; then
    adb shell pm grant "$pkg" android.permission.READ_EXTERNAL_STORAGE
    adb shell pm grant "$pkg" android.permission.WRITE_EXTERNAL_STORAGE
else
    adb shell appops set --uid "$pkg" MANAGE_EXTERNAL_STORAGE allow
fi
# Real, tiny deterministic files. No copyrighted assets or user data.
export SELECTION_FIXTURE="$RUNNER_TEMP/PandoraSelectionTest"
python3 - <<'PY'
import os,struct,zlib,pathlib,zipfile
root=pathlib.Path(os.environ["SELECTION_FIXTURE"])
root.mkdir()
def chunk(kind,data):
    return struct.pack(">I",len(data))+kind+data+struct.pack(">I",zlib.crc32(kind+data)&0xffffffff)
png=b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",32,32,8,2,0,0,0))+chunk(b"IDAT",zlib.compress((b"\x00"+b"\x28\x78\xd4"*32)*32))+chunk(b"IEND",b"")
for x in range(180): (root/f"photo-{x:03}.png").write_bytes(png)
for name in ("folder-a","folder-b"):
    folder=root/name
    folder.mkdir()
    (folder/"selection-note.txt").write_text("Pandora test "+name,encoding="utf-8")
    (folder/"album-cover.png").write_bytes(png)
with zipfile.ZipFile(root/"selection-archive.zip","w",zipfile.ZIP_DEFLATED) as z:
    z.writestr("archive-folder/","")
    for x in range(16): z.writestr(f"entry-{x:02}.txt",f"fixture {x}")
PY
adb push "$SELECTION_FIXTURE" /sdcard/ >/dev/null
adb logcat -c
adb shell am start -W -n "$pkg/.PandoraWebActivity"
pid=""
for i in {1..45}; do
    pid=$( (adb shell pidof "$pkg" || true) | tr -d '\r' | cut -d' ' -f1)
    if [[ -n "$pid" ]] && adb shell cat /proc/net/unix | grep "webview_devtools_remote_$pid" >/dev/null; then break; fi
    sleep 2
done
[[ -n "$pid" ]]
adb forward tcp:9222 "localabstract:webview_devtools_remote_$pid"
node .github/scripts/selection-runtime.cjs 2>&1 | tee "$dir/result.txt"
printf '\nSelection runtime smoke passed on API %s. Diagnostic timings belong to the emulator only.\n' "$API" >> "$GITHUB_STEP_SUMMARY"
