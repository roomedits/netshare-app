#!/bin/bash
set -e
ROOT=/workspace/hotspot-app
SDK=/tmp/sdk
BT=$SDK/buildtools/android-11
PLAT=$SDK/platform/android-11/android.jar
JDK=$SDK/jdk
ZX=${ZX:-/tmp/dl/zxing-core-3.5.3.jar}
OUT=$ROOT/build
rm -rf $OUT
mkdir -p $OUT/res $OUT/gen $OUT/classes $OUT/dex

echo "[1/6] aapt2 compile"
$BT/aapt2 compile --dir $ROOT/app/res -o $OUT/res/resources.zip

echo "[2/6] aapt2 link"
$BT/aapt2 link -o $OUT/base.apk -I $PLAT \
  --manifest $ROOT/app/AndroidManifest.xml \
  -R $OUT/res/resources.zip --java $OUT/gen \
  --min-sdk-version 26 --target-sdk-version 30 \
  --version-code 3 --version-name 1.2 --auto-add-overlay

echo "[3/6] javac"
$JDK/bin/javac -encoding UTF-8 -nowarn -source 8 -target 8 -bootclasspath $PLAT -cp $ZX \
  -d $OUT/classes $(find $ROOT/app/src $OUT/gen -name '*.java')

echo "[4/6] d8"
$BT/d8 --lib $PLAT --min-api 26 --output $OUT/dex \
  $(find $OUT/classes -name '*.class') $ZX

echo "[5/6] package + align"
python3 - "$OUT" <<'PY'
import sys, zipfile, shutil, os
out=sys.argv[1]
shutil.copy(os.path.join(out,'base.apk'), os.path.join(out,'unaligned.apk'))
z=zipfile.ZipFile(os.path.join(out,'unaligned.apk'),'a',zipfile.ZIP_DEFLATED)
z.write(os.path.join(out,'dex','classes.dex'),'classes.dex')
z.close()
print('classes.dex added')
PY
$BT/zipalign -f -p 4 $OUT/unaligned.apk $OUT/aligned.apk

echo "[6/6] sign"
KS=$ROOT/keystore.jks
if [ ! -f $KS ]; then
  $JDK/bin/keytool -genkeypair -keystore $KS -alias netshare -keyalg RSA -keysize 2048 \
    -validity 10950 -storepass netshare2026 -keypass netshare2026 \
    -dname "CN=Mohamed Ibrahim Soliman, OU=NetShare, O=NetShare, L=Cairo, C=EG" >/dev/null 2>&1
fi
$BT/apksigner sign --ks $KS --ks-pass pass:netshare2026 --key-pass pass:netshare2026 \
  --out $OUT/netshare.apk $OUT/aligned.apk
$BT/apksigner verify --print-certs $OUT/netshare.apk | head -4
ls -l $OUT/netshare.apk
echo DONE
