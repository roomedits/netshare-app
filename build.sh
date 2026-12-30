#!/bin/bash
# Build NetShare without Gradle: aapt2 + javac + d8 + apksigner.
#
# Needs: JDK 17, Android build-tools 30.0.3, platform android-30, ZXing core jar.
# Point these at your install (or export them before running):
#   ANDROID_BT      build-tools 30.0.3 directory (has aapt2, d8, zipalign, apksigner)
#   ANDROID_JAR     platforms/android-30/android.jar
#   JDK             JDK 17 home
#   ZXING_JAR       zxing-core-3.5.3.jar from Maven Central
set -e

BT=${ANDROID_BT:?set ANDROID_BT to build-tools 30.0.3}
ANDROID_JAR=${ANDROID_JAR:?set ANDROID_JAR to platforms/android-30/android.jar}
JDK=${JDK:-$(dirname "$(dirname "$(command -v javac)")")}
ZXING_JAR=${ZXING_JAR:?set ZXING_JAR to zxing-core-3.5.3.jar}

ROOT=$(cd "$(dirname "$0")" && pwd)
OUT=$ROOT/build
rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "[1/6] aapt2 compile"
"$BT/aapt2" compile --dir "$ROOT/app/res" -o "$OUT/res/resources.zip"

echo "[2/6] aapt2 link"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" \
  --manifest "$ROOT/app/AndroidManifest.xml" \
  -R "$OUT/res/resources.zip" --java "$OUT/gen" \
  --min-sdk-version 26 --target-sdk-version 30 \
  --version-code 2 --version-name 1.1 --auto-add-overlay

echo "[3/6] javac"
"$JDK/bin/javac" -encoding UTF-8 -nowarn -source 8 -target 8 \
  -bootclasspath "$ANDROID_JAR" -cp "$ZXING_JAR" \
  -d "$OUT/classes" $(find "$ROOT/app/src" "$OUT/gen" -name '*.java')

echo "[4/6] d8"
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class') "$ZXING_JAR"

echo "[5/6] package + align"
python3 - "$OUT" <<'PY'
import sys, zipfile, shutil, os
out = sys.argv[1]
shutil.copy(os.path.join(out, 'base.apk'), os.path.join(out, 'unaligned.apk'))
z = zipfile.ZipFile(os.path.join(out, 'unaligned.apk'), 'a', zipfile.ZIP_DEFLATED)
z.write(os.path.join(out, 'dex', 'classes.dex'), 'classes.dex')
z.close()
PY
"$BT/zipalign" -f -p 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"

echo "[6/6] sign (a throwaway key is created on first run; keep it to keep upgrades working)"
KS=$ROOT/netshare-release.jks
if [ ! -f "$KS" ]; then
  "$JDK/bin/keytool" -genkeypair -keystore "$KS" -alias netshare -keyalg RSA -keysize 2048 \
    -validity 10950 -storepass netshare2026 -keypass netshare2026 \
    -dname "CN=NetShare, O=NetShare, C=EG" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:netshare2026 --key-pass pass:netshare2026 \
  --out "$OUT/netshare.apk" "$OUT/aligned.apk"
echo "APK: $OUT/netshare.apk"
