#!/usr/bin/env bash
# Only for a fresh, disposable GitHub-hosted emulator. No access to signing material.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
[[ "$API" == 29 || "$API" == 35 ]]
image="system-images;android-$API;google_apis;x86_64"
sdkmanager 'platform-tools' 'emulator' "$image" >/dev/null
echo no | avdmanager create avd -n pandora -k "$image" -d pixel_2
test -e /dev/kvm
sudo chown "$(id -un)" /dev/kvm
export ANDROID_SERIAL=emulator-5554
"$ANDROID_HOME/emulator/emulator" -avd pandora -port 5554 -no-window -no-snapshot -no-audio -no-boot-anim -gpu swiftshader_indirect -no-metrics > "$RUNNER_TEMP/emulator.log" 2>&1 &
emu=$!
trap 'kill "$emu" 2>/dev/null || true' EXIT
old="$RUNNER_TEMP/previous.apk"
curl --fail --location --retry 3 --silent --show-error https://github.com/MxlFall/Pandora/releases/download/apk-retention-run-48094207685-1/Pandora-v0.38-build84.apk -o "$old"
echo "2f18dd1463f80c66b7b095b8ac33d86114b2e5975c68cd6f2fa76faa047d500d  $old" | sha256sum -c -
timeout 240 adb wait-for-device || { tail -30 "$RUNNER_TEMP/emulator.log"; exit 1; }
timeout 240 bash -c 'until [[ "$(adb shell getprop sys.boot_completed | tr -d "\r")" == 1 ]]; do sleep 3; done'
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
package=com.mxlfall.pandora
adb install -g "$old"
version(){
    adb shell dumpsys package "$package" > "$RUNNER_TEMP/package.txt"
    grep -F "versionCode=$1 " "$RUNNER_TEMP/package.txt"
}
version 84
if [[ "$API" == 35 ]]; then adb shell appops set --uid "$package" MANAGE_EXTERNAL_STORAGE allow; fi
launch(){
    adb shell am start -W -n "$package/.PandoraWebActivity"
    sleep 6
}
launch
adb shell am force-stop "$package"
adb install -r -g "$RUNNER_TEMP/signed/app-release.apk"
version 85
echo "Instalação sobre o build 84 aprovada na API $API" >> "$GITHUB_STEP_SUMMARY"
launch
adb shell pidof "$package"
adb shell dumpsys webviewupdate | grep -i 'Current WebView' || true
adb shell uiautomator dump /sdcard/pandora.xml
adb exec-out cat /sdcard/pandora.xml > "$RUNNER_TEMP/home.xml"
python3 - <<'PYTHON'
import os, re, subprocess, time, xml.etree.ElementTree as ET
home=ET.parse(os.environ["RUNNER_TEMP"] + "/home.xml")
def label(n):
    return " ".join(n.get(k,"") for k in ("text","content-desc"))
labels=" ".join(map(label,home.iter("node")))
print("Home",labels[:480])
assert "Analisador" in labels and "Galeria" in labels
music=next(n for n in home.iter("node") if "Música" in label(n))
x,y,u,v=map(int,re.findall(r"\d+",music.get("bounds")))
subprocess.run(["adb","shell","input","tap",str((x+u)//2),str((y+v)//2)],check=True)
time.sleep(3)
def screen():
    subprocess.run(["adb","shell","uiautomator","dump","/sdcard/pandora.xml"],check=True)
    tree=ET.fromstring(subprocess.check_output(["adb","exec-out","cat","/sdcard/pandora.xml"]))
    return " ".join(map(label,tree.iter("node")))
assert "Playlists" in screen()
subprocess.run(["adb","shell","input","keyevent","KEYCODE_BACK"],check=True)
time.sleep(2)
assert "Analisador" in screen()
PYTHON
echo "Início, Música e Voltar aprovados na API $API" >> "$GITHUB_STEP_SUMMARY"
