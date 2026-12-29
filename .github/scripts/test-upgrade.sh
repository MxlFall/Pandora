#!/usr/bin/env bash
# Only for a fresh, disposable GitHub-hosted emulator. No access to signing material.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
[[ "$API" == 29 || "$API" == 35 ]]
image="system-images;android-$API;google_apis;x86_64"
sdkmanager 'platform-tools' 'emulator' "$image" >/dev/null
export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
echo no | avdmanager create avd --force -n pandora -k "$image" -d pixel_2 -p "$ANDROID_AVD_HOME/pandora.avd"
avdmanager list avd
# New command line tools may write .ini under the XDG config folder instead.
if [[ ! -s "$ANDROID_AVD_HOME/pandora.ini" ]]; then
    ini=$(find "$HOME" "$RUNNER_TEMP" -name pandora.ini -type f -print -quit 2>/dev/null || true)
    if [[ -s "$ini" ]]; then
        cp "$ini" "$ANDROID_AVD_HOME/pandora.ini"
    else
        test -s "$ANDROID_AVD_HOME/pandora.avd/config.ini"
        printf 'avd.ini.encoding=UTF-8\npath=%s/pandora.avd\ntarget=android-%s\n' "$ANDROID_AVD_HOME" "$API" > "$ANDROID_AVD_HOME/pandora.ini"
    fi
fi
"$ANDROID_HOME/emulator/emulator" -list-avds | grep -Fx pandora
test -e /dev/kvm
sudo chown "$(id -un)" /dev/kvm
export ANDROID_SERIAL=emulator-5554
"$ANDROID_HOME/emulator/emulator" -avd pandora -port 5554 -no-window -no-snapshot -no-audio -no-boot-anim -gpu swiftshader_indirect -no-metrics > "$RUNNER_TEMP/emulator.log" 2>&1 &
emu=$!
collect_diagnostics(){
    local status=$?
    trap - EXIT
    set +e
    if [[ "$status" != 0 ]]; then
        local dir="$RUNNER_TEMP/pandora-diagnostics"
        mkdir -p "$dir"
        timeout 15 adb exec-out screencap -p > "$dir/screen.png"
        timeout 20 adb shell uiautomator dump /sdcard/pandora-diagnostic.xml > "$dir/dump.log" 2>&1
        timeout 10 adb exec-out cat /sdcard/pandora-diagnostic.xml > "$dir/window.xml"
        timeout 10 adb logcat -d -t 1500 > "$dir/logcat.txt"
        timeout 10 adb shell dumpsys webviewupdate > "$dir/webview.txt"
        timeout 10 adb shell dumpsys activity activities > "$dir/activities.txt"
    fi
    kill "$emu" 2>/dev/null || true
    exit "$status"
}
trap collect_diagnostics EXIT
if [[ "$GITHUB_REF_NAME" == correcoes/pandora-0.43 ]]; then
    old="$RUNNER_TEMP/previous-042/app-release.apk"
    echo "a5b0bbbee5f96cf4a8a3d746ce6b1619d36cabce0bf9e3724581b0945267a42e  $old" | sha256sum -c -
    baseline=88
elif [[ "$GITHUB_REF_NAME" == correcoes/pandora-0.42 ]]; then
    old="$RUNNER_TEMP/previous-041/app-release.apk"
    echo "24b87de59b5c3a9616daf82d7e8ea16ab9a7c476eab25549da0587842731ac94  $old" | sha256sum -c -
    baseline=87
else
    old="$RUNNER_TEMP/previous.apk"
    curl --fail --location --retry 3 --silent --show-error https://github.com/MxlFall/Pandora/releases/download/apk-retention-run-48094207685-1/Pandora-v0.38-build84.apk -o "$old"
    echo "2f18dd1463f80c66b7b095b8ac33d86114b2e5975c68cd6f2fa76faa047d500d  $old" | sha256sum -c -
    baseline=84
fi
adb start-server
for i in {1..90}; do
    if ! kill -0 "$emu" 2>/dev/null; then tail -40 "$RUNNER_TEMP/emulator.log"; exit 1; fi
    if [[ "$(adb get-state 2>/dev/null || true)" == device ]]; then break; fi
    sleep 2
done
adb get-state
timeout 160 bash -c 'until [[ "$(adb shell getprop sys.boot_completed | tr -d "\r")" == 1 ]]; do sleep 3; done'
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
package=com.mxlfall.pandora
adb install -g "$old"
version(){
    adb shell dumpsys package "$package" > "$RUNNER_TEMP/package.txt"
    grep -F "versionCode=$1 " "$RUNNER_TEMP/package.txt"
}
version "$baseline"
if [[ "$API" == 35 ]]; then adb shell appops set --uid "$package" MANAGE_EXTERNAL_STORAGE allow; fi
launch(){
    adb shell am start -W -n "$package/.PandoraWebActivity"
    sleep 6
}
launch
adb shell am force-stop "$package"
adb install -r -g "$RUNNER_TEMP/signed/app-release.apk"
if [[ "$GITHUB_REF_NAME" == correcoes/pandora-0.43 ]]; then version 89; elif [[ "$GITHUB_REF_NAME" == correcoes/pandora-0.42 ]]; then version 88; elif [[ "$GITHUB_REF_NAME" == correcoes/pandora-0.41 ]]; then version 87; else version 86; fi
echo "Instalação sobre o build $baseline aprovada na API $API" >> "$GITHUB_STEP_SUMMARY"
launch
adb shell pidof "$package" || { adb logcat -d -b crash -t 30; exit 1; }
adb shell settings put secure show_ime_with_hard_keyboard 0
adb shell wm dismiss-keyguard
adb shell dumpsys activity activities | grep -i 'ResumedActivity' | head -3 || true
adb logcat -d -s chromium:W | tail -10
adb shell dumpsys webviewupdate | grep -i 'Current WebView' || true
python3 - <<'PYTHON'
import os, re, subprocess, time, xml.etree.ElementTree as ET
def label(n):
    return " ".join(n.get(k,"") for k in ("text","content-desc"))
def screen():
    for attempt in range(3):
        try:
            subprocess.run(["adb","shell","uiautomator","dump","/sdcard/pandora.xml"],check=True,timeout=20)
            raw=subprocess.check_output(["adb","exec-out","cat","/sdcard/pandora.xml"],timeout=20)
            if not raw:raise ValueError("Resposta vazia do uiautomator")
            tree=ET.fromstring(raw)
            with open(os.environ["RUNNER_TEMP"]+"/home.xml","wb") as output:output.write(raw)
            result=" ".join(map(label,tree.iter("node")))
            print("Screen",result[:420])
            return result,tree
        except (subprocess.CalledProcessError,subprocess.TimeoutExpired,ET.ParseError,ValueError):
            if attempt==2:raise
            time.sleep(1)
def wait_for(required,timeout=45):
    deadline=time.time()+timeout
    while True:
        result,tree=screen()
        if tree is not None and all(text in result for text in required):return tree
        if time.time()>=deadline:raise AssertionError("Elementos não apareceram: "+", ".join(required))
        time.sleep(1)
home=wait_for(("Analisador","Galeria","Música"))
music=next(n for n in home.iter("node") if "Música" in label(n))
x,y,u,v=map(int,re.findall(r"\d+",music.get("bounds")))
subprocess.run(["adb","shell","input","tap",str((x+u)//2),str((y+v)//2)],check=True)
wait_for(("Playlists",),30)
subprocess.run(["adb","shell","input","keyevent","KEYCODE_BACK"],check=True)
wait_for(("Analisador",),30)
PYTHON
echo "Início, Música e Voltar aprovados na API $API" >> "$GITHUB_STEP_SUMMARY"
