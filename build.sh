#!/usr/bin/env bash
# Builds OneRec.apk with the Android SDK command line tools only. No Gradle.
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_SDK:-/workspace/sdk}"
BT="$SDK/android-16"                 # build-tools 36.0.0
PLATFORM="$SDK/android-36/android.jar"
KS="signing/onerec.jks"
KS_PASS="onerec"

OUT=build
rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "[1/6] resources"
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"
"$BT/aapt2" link \
  -o "$OUT/base.apk" \
  -I "$PLATFORM" \
  --manifest app/src/main/AndroidManifest.xml \
  -R "$OUT/res.zip" \
  --java "$OUT/gen" \
  --min-sdk-version 29 \
  --target-sdk-version 34 \
  --version-code 1 \
  --version-name 1.0 \
  --auto-add-overlay

echo "[2/6] java"
ECJ="$SDK/tools/ecj.jar"
java -jar "$ECJ" -1.8 -nowarn -proceedOnError -bootclasspath "$PLATFORM" \
  -classpath "$OUT/gen" -d "$OUT/classes" \
  $(find app/src/main/java "$OUT/gen" -name '*.java')

echo "[3/6] dex"
"$BT/d8" --lib "$PLATFORM" --min-api 29 --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

echo "[4/6] package"
python3 - "$OUT" <<'PY'
import shutil, sys, zipfile, os
out = sys.argv[1]
shutil.copyfile(os.path.join(out, "base.apk"), os.path.join(out, "unsigned.apk"))
with zipfile.ZipFile(os.path.join(out, "unsigned.apk"), "a", zipfile.ZIP_DEFLATED) as z:
    z.write(os.path.join(out, "dex", "classes.dex"), "classes.dex")
PY

echo "[5/6] align"
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "[6/6] sign"
if [ ! -f "$KS" ]; then
  mkdir -p signing
  keytool -genkeypair -keystore "$KS" -alias onerec -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=OneRec, OU=OneRec, O=OneRec, L=Cairo, C=EG" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --v1-signing-enabled true --v2-signing-enabled true \
  --out OneRec.apk "$OUT/aligned.apk"
"$BT/apksigner" verify --print-certs OneRec.apk | head -5
ls -la OneRec.apk
