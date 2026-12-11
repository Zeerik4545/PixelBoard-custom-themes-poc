#!/usr/bin/env bash
# Rebuild the PixelBoard + custom-themes TEST APK on top of an official PixelBoard APK.
# Usage: ./rebuild.sh [path/to/PixelBoard-x.y.z.apk]
set -euo pipefail
cd "$(dirname "$0")"
SRC_APK="${1:-apk/PixelBoard-1.4.0.apk}"
SDK="$HOME/Library/Android/sdk"
BT="$SDK/build-tools/36.0.0"
AJAR="$SDK/platforms/android-37.0/android.jar"
OFFICIAL_DIGEST=07E18F42EC4F5F179DD25B8EFAB17C992A1FABF7E2DEB37E4C4972E9E830E63D
OUT=build/PixelBoard-themes-test.apk

mkdir -p build
[ -f build/test.keystore ] || keytool -genkeypair -keystore build/test.keystore -alias test \
  -storepass testtest -keypass testtest -keyalg RSA -keysize 2048 -validity 3650 \
  -dname "CN=PixelBoard Themes Test" >/dev/null
TEST_DIGEST=$(keytool -list -v -keystore build/test.keystore -storepass testtest -alias test \
  | awk '/SHA256:/{print $2}' | tr -d ':')

echo "== 1. Compile importer"
rm -rf importer/classes importer/dex && mkdir -p importer/classes importer/dex
javac --release 11 -nowarn -cp "$AJAR" -d importer/classes $(find importer/src -name '*.java') 2>&1 | grep -v '^Note' || true
"$BT/d8" --min-api 29 --lib "$AJAR" --output importer/dex $(find importer/classes -name '*.class')

echo "== 2. Decode APK (resources + raw dex)"
rm -rf decoded decoded-src
apktool d -s -f -o decoded "$SRC_APK" >/dev/null
apktool d -r -f -o decoded-src "$SRC_APK" >/dev/null

echo "== 3. Point signature self-check at the test key"
F=$(grep -rl "$OFFICIAL_DIGEST" decoded-src/smali* | head -1)
DIR=$(echo "$F" | cut -d/ -f2)          # smali or smali_classesN
sed -i '' "s/$OFFICIAL_DIGEST/$TEST_DIGEST/" "$F"
for d in decoded-src/smali*; do [ "$(basename "$d")" = "$DIR" ] || rm -rf "$d"; done
if [ "$DIR" != "smali" ]; then mv "decoded-src/$DIR" decoded-src/smali; fi
apktool b -o build/src-tmp.apk decoded-src >/dev/null
DEXNAME=classes.dex; [ "$DIR" = "smali" ] || DEXNAME="classes${DIR#smali_classes}.dex"
unzip -p build/src-tmp.apk classes.dex > "decoded/$DEXNAME"

echo "== 4. Add importer dex + manifest entry"
N=$(ls decoded/classes*.dex | wc -l | tr -d ' '); cp importer/dex/classes.dex "decoded/classes$((N+1)).dex"
sed -i '' '/<memory-budget android:r0x010106be=/d' decoded/AndroidManifest.xml
python3 - <<'EOF'
p='decoded/AndroidManifest.xml'
s=open(p).read()
act='''        <activity android:name="com.akshaykadam.pixelboard.themes.ThemeImportActivity" android:exported="true" android:label="Custom themes" android:theme="@android:style/Theme.DeviceDefault.DayNight" android:taskAffinity="com.akshaykadam.pixelboard.themes" android:icon="@mipmap/ic_app">
            <intent-filter>
                <action android:name="android.intent.action.VIEW"/>
                <action android:name="android.intent.action.SEND"/>
                <category android:name="android.intent.category.DEFAULT"/>
                <data android:mimeType="application/zip"/>
                <data android:mimeType="application/octet-stream"/>
            </intent-filter>
        </activity>
'''
if 'ThemeImportActivity' not in s:
    s=s.replace('    </application>', act+'    </application>',1)
open(p,'w').write(s)
EOF

echo "== 4c. Add Custom themes row to PixelBoard settings"
python3 - <<'PYEOF'
import re
row = (' <com.google.android.libraries.inputmethod.settings.widget.HeaderPreference android:icon="@drawable/drawable_0x7f0804b3"'
       ' android:persistent="false" android:title="Custom themes" android:summary="Import Rboard themes" android:key="pixelboard_custom_themes_entry">'
       '<intent android:targetPackage="com.akshaykadam.pixelboard" android:action="android.intent.action.MAIN"'
       ' android:targetClass="com.akshaykadam.pixelboard.themes.ThemeImportActivity" /></com.google.android.libraries.inputmethod.settings.widget.HeaderPreference>')
for x in ('decoded/res/xml/settings.xml', 'decoded/res/xml/settings_legacy.xml'):
    t = open(x).read()
    if 'pixelboard_custom_themes_entry' not in t:
        t, n = re.subn(r'(<[^<>]*ThemeListingFragment"\s*/>)', lambda m: m.group(1) + row, t, count=1)
        assert n == 1, x
    open(x, 'w').write(t)
PYEOF

echo "== 5. Build, align, sign"
apktool b -o build/unsigned.apk decoded >/dev/null
"$BT/zipalign" -P 16 -f 4 build/unsigned.apk build/aligned.apk
"$BT/apksigner" sign --ks build/test.keystore --ks-pass pass:testtest --out "$OUT" build/aligned.apk 2>/dev/null
rm -f build/unsigned.apk build/aligned.apk build/src-tmp.apk
echo "Built $OUT"
