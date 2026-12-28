#!/usr/bin/env bash
# Generate a tiny, original, signed base and language split using Android build tools.
set -euo pipefail
out="$(realpath -m "$1")"
mkdir -p "$out"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
bt="$ANDROID_HOME/build-tools/35.0.0"
mkdir -p "$work/res/values" "$work/res/values-en"
cat > "$work/AndroidManifest.xml" <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.mxlfall.pandora.fixture" android:versionCode="7" android:versionName="1.0">
  <uses-sdk android:minSdkVersion="23" android:targetSdkVersion="35"/>
  <application android:label="@string/app_name" android:hasCode="false"/>
</manifest>
XML
printf '<resources><string name="app_name">Pandora test fixture</string></resources>\n' > "$work/res/values/strings.xml"
printf '<resources><string name="app_name">Pandora test fixture EN</string></resources>\n' > "$work/res/values-en/strings.xml"
"$bt/aapt2" compile --dir "$work/res" -o "$work/res.zip"
"$bt/aapt2" link -o "$work/base.apk" -I "$ANDROID_HOME/platforms/android-35/android.jar" --manifest "$work/AndroidManifest.xml" --split "$work/config.en.apk:en" "$work/res.zip"
keytool -genkeypair -keystore "$work/test.jks" -storepass testpass -keypass testpass -alias fixture -dname 'CN=Pandora Synthetic Fixture' -keyalg RSA -keysize 2048 -validity 3650 >/dev/null 2>&1
for name in base config.en; do
    "$bt/apksigner" sign --ks "$work/test.jks" --ks-pass pass:testpass --key-pass pass:testpass --out "$work/$name.signed.apk" "$work/$name.apk"
    "$bt/apksigner" verify "$work/$name.signed.apk"
done
python3 - "$work" "$out" <<'PY'
import sys,zipfile,pathlib
work,out=map(pathlib.Path,sys.argv[1:])
with zipfile.ZipFile(out/'signed-split.xapk','w',zipfile.ZIP_STORED) as z:
    z.write(work/'config.en.signed.apk','nested/nonstandard-language.apk')
    z.write(work/'base.signed.apk','nested/nonstandard-main.apk')
PY
