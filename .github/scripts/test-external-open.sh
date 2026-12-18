#!/usr/bin/env bash
# Disposable GitHub-hosted emulator only. No release signing or shared files.
set -euo pipefail
[[ "$GITHUB_ACTIONS" == true && "$RUNNER_ENVIRONMENT" == github-hosted ]]
[[ "$API" == 29 || "$API" == 35 ]]
fixture=.github/fixtures/external-open
tmp="$RUNNER_TEMP/external-fixture"
mkdir -p "$tmp/classes" "$tmp/dex"
tools="$ANDROID_HOME/build-tools/35.0.0"
androidjar="$ANDROID_HOME/platforms/android-35/android.jar"
javac -encoding UTF-8 -source 8 -target 8 -classpath "$androidjar" -d "$tmp/classes" "$fixture/"*.java
"$tools/d8" --lib "$androidjar" --output "$tmp/dex" $(find "$tmp/classes" -name '*.class')
"$tools/aapt2" link -I "$androidjar" --manifest "$fixture/AndroidManifest.xml" -o "$tmp/unsigned.apk"
(cd "$tmp/dex"; zip -q "$tmp/unsigned.apk" classes.dex)
"$tools/zipalign" -f 4 "$tmp/unsigned.apk" "$tmp/aligned.apk"
keytool -genkeypair -keystore "$tmp/debug.jks" -storepass android -keypass android -alias fixture -keyalg RSA -keysize 2048 -validity 30 -dname CN=PandoraTest >/dev/null 2>&1
"$tools/apksigner" sign --ks "$tmp/debug.jks" --ks-key-alias fixture --ks-pass pass:android --key-pass pass:android --out "$tmp/fixture.apk" "$tmp/aligned.apk"
image="system-images;android-$API;google_apis;x86_64"
sdkmanager 'platform-tools' 'emulator' "$image" >/dev/null
export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
echo no | avdmanager create avd --force -n pandora-external -k "$image" -d pixel_2 -p "$ANDROID_AVD_HOME/pandora-external.avd"
if [[ ! -s "$ANDROID_AVD_HOME/pandora-external.ini" ]]; then
    ini=$(find "$HOME" "$RUNNER_TEMP" -name pandora-external.ini -type f -print -quit 2>/dev/null || true)
    if [[ -s "$ini" ]]; then cp "$ini" "$ANDROID_AVD_HOME/pandora-external.ini"
    else
        test -s "$ANDROID_AVD_HOME/pandora-external.avd/config.ini"
        printf 'avd.ini.encoding=UTF-8\npath=%s/pandora-external.avd\ntarget=android-%s\n' "$ANDROID_AVD_HOME" "$API" > "$ANDROID_AVD_HOME/pandora-external.ini"
    fi
fi
test -e /dev/kvm
sudo chown "$(id -un)" /dev/kvm
export ANDROID_SERIAL=emulator-5554
"$ANDROID_HOME/emulator/emulator" -avd pandora-external -port 5554 -no-window -no-snapshot -noaudio -no-boot-anim -gpu swiftshader_indirect -no-metrics > "$RUNNER_TEMP/emulator.log" 2>&1 &
emu=$!
cleanup(){
    local status=$?
    trap - EXIT
    set +e
    if [[ "$status" != 0 ]]; then
        dir="$RUNNER_TEMP/external-diagnostics";mkdir -p "$dir"
        timeout 15 adb exec-out screencap -p > "$dir/screen.png"
        timeout 20 adb shell uiautomator dump /sdcard/external-diagnostic.xml > "$dir/dump.log" 2>&1
        timeout 10 adb exec-out cat /sdcard/external-diagnostic.xml > "$dir/window.xml"
        head -c 12000 "$dir/window.xml" || true
        timeout 10 adb logcat -d -t 1800 > "$dir/logcat.txt"
        timeout 10 adb shell dumpsys activity activities > "$dir/activities.txt"
        timeout 10 adb shell dumpsys webviewupdate > "$dir/webview.txt"
    fi
    kill "$emu" 2>/dev/null || true
    exit "$status"
}
trap cleanup EXIT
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
adb install "$PANDORA_APK"
adb install "$tmp/fixture.apk"
# Do not grant all-files or legacy storage permissions. The provider is
# nonexported, and only a per-file read grant makes the normal cases accessible.
python3 - <<'PY'
import subprocess,time,xml.etree.ElementTree as ET
p='com.mxlfall.pandora'
origin='com.mxlfall.pandorafixture'
def adb(*args,timeout=20):
    return subprocess.check_output(['adb',*args],text=True,timeout=timeout).strip()
def resumed(component):
    s=adb('shell','dumpsys','activity','activities')
    return any(component in line for line in s.splitlines() if 'ResumedActivity' in line or 'topResumedActivity' in line)
def wait_until(predicate,label,seconds=50):
    end=time.monotonic()+seconds
    while time.monotonic()<end:
        try:
            if predicate(): return
        except (subprocess.SubprocessError,ET.ParseError): pass
        time.sleep(2)
    raise AssertionError(label)
def screen_contains(label):
    adb('shell','uiautomator','dump','/sdcard/external-test.xml',timeout=15)
    root=ET.fromstring(adb('exec-out','cat','/sdcard/external-test.xml'))
    # The first immersive viewer on a fresh Android installation is covered
    # by the OS's own introductory popup. Close only that identified system
    # popup; the original filename/content assertion still has to pass.
    nodes=list(root.iter('node'))
    if any(n.get('resource-id')=='android:id/immersive_cling_title' for n in nodes):
        button=next((n for n in nodes if n.get('resource-id')=='android:id/ok' and n.get('package')=='android'),None)
        if button is not None:
            import re
            x,y,u,v=map(int,re.findall(r'\d+',button.get('bounds','')))
            adb('shell','input','tap',str((x+u)//2),str((y+v)//2))
            print('Dismissed Android immersive-mode introduction',flush=True)
            return False
    return any(label in n.attrib.get(k,'') for n in nodes for k in ('text','content-desc'))
def source_checksum(name):
    return adb('shell','run-as',origin,'sha256sum','files/'+name)
def clean():
    return not adb('shell','run-as',p,'ls','-A','cache/external-view')
def open_case(kind,name,component,label):
    adb('shell','am','force-stop',origin)
    adb('shell','am','start','-W','-n',origin+'/.OriginActivity','--es','fixture',kind,timeout=35)
    wait_until(lambda:resumed(p+'/.'+component),kind+' did not open '+component)
    wait_until(lambda:screen_contains(label),kind+' viewer did not display '+label)
    before=source_checksum(name)
    adb('shell','input','keyevent','KEYCODE_BACK')
    wait_until(lambda:resumed(origin+'/.OriginActivity'),kind+' did not return to source app')
    assert before==source_checksum(name),kind+' source modified'
    wait_until(clean,kind+' cached file not released',15)
    print(kind,'granted URI, native viewer, back, immutable source, temporary cleanup OK',flush=True)
open_case('image','external-image.png','PandoraMediaActivity','external-image.png')
open_case('pdf','external-document.pdf','PandoraDocumentActivity','external-document.pdf')
open_case('zip','external-archive.zip','PandoraWebActivity','case-folder')
open_case('xapk','external-package.xapk','PandoraWebActivity','base.apk')
adb('shell','am','force-stop',origin)
adb('shell','am','start','-W','-n',origin+'/.OriginActivity','--es','fixture','denied')
wait_until(lambda:resumed(p+'/.PandoraExternalOpenActivity'),'denied case receiver not visible')
wait_until(lambda:screen_contains('Não foi possível abrir'),'URI without grant was not rejected')
adb('shell','input','keyevent','KEYCODE_BACK')
wait_until(lambda:resumed(origin+'/.OriginActivity'),'denied case did not return')
wait_until(clean,'denied URI left a cached file',15)
print('URI without grant rejected',flush=True)
PY
echo "ACTION_VIEW com URI concedido, retorno e limpeza aprovados na API $API" >> "$GITHUB_STEP_SUMMARY"
