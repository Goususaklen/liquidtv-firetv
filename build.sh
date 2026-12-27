#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="/home/antigravity/LiquidTV"
BUILD_TOOLS="/opt/android-sdk/build-tools/35.0.0"
PLATFORM_JAR="/opt/android-sdk/platforms/android-34/android.jar"
OUT_APK="/home/antigravity/LiquidTV-FireTV.apk"

BUILD_DIR="$PROJECT_DIR/build"
GEN_DIR="$BUILD_DIR/gen"
CLASSES_DIR="$BUILD_DIR/classes"
DEX_DIR="$BUILD_DIR/dex"
RES_ZIP="$BUILD_DIR/res.zip"
UNSIGNED_APK="$BUILD_DIR/unsigned.apk"
ALIGNED_APK="$BUILD_DIR/aligned.apk"
KEYSTORE="$BUILD_DIR/liquidtv-debug.keystore"

rm -rf "$GEN_DIR" "$CLASSES_DIR" "$DEX_DIR" "$RES_ZIP" "$UNSIGNED_APK" "$ALIGNED_APK"
mkdir -p "$GEN_DIR" "$CLASSES_DIR" "$DEX_DIR"

echo "==> 1/5 Compiling resources with aapt2..."
"$BUILD_TOOLS/aapt2" compile --dir "$PROJECT_DIR/res" -o "$RES_ZIP"

echo "==> 2/5 Linking resources & generating R.java..."
"$BUILD_TOOLS/aapt2" link \
  -I "$PLATFORM_JAR" \
  --manifest "$PROJECT_DIR/AndroidManifest.xml" \
  --java "$GEN_DIR" \
  --min-sdk-version 25 \
  --target-sdk-version 34 \
  --version-code 1 \
  --version-name "1.0.0" \
  --auto-add-overlay \
  -o "$UNSIGNED_APK" \
  "$RES_ZIP"

echo "==> 3/5 Compiling Java sources..."
mapfile -t JAVA_FILES < <(find "$PROJECT_DIR/src" "$GEN_DIR" -name "*.java" | sort)
javac \
  --release 11 \
  -classpath "$PLATFORM_JAR" \
  -d "$CLASSES_DIR" \
  "${JAVA_FILES[@]}"

echo "==> 4/5 Converting bytecode to DEX with d8..."
mapfile -t CLASS_FILES < <(find "$CLASSES_DIR" -name "*.class" | sort)
"$BUILD_TOOLS/d8" \
  --lib "$PLATFORM_JAR" \
  --min-api 25 \
  --output "$DEX_DIR" \
  "${CLASS_FILES[@]}"

echo "==> 5/5 Packaging, aligning & signing APK..."
(cd "$DEX_DIR" && zip -q -u "$UNSIGNED_APK" classes.dex)
"$BUILD_TOOLS/zipalign" -f -p 4 "$UNSIGNED_APK" "$ALIGNED_APK"

if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -v \
    -keystore "$KEYSTORE" \
    -storepass liquidtv123 \
    -keypass liquidtv123 \
    -alias liquidtv \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=LiquidTV,O=LiquidTV,C=US" >/dev/null 2>&1
fi

"$BUILD_TOOLS/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass pass:liquidtv123 \
  --key-pass pass:liquidtv123 \
  --ks-key-alias liquidtv \
  --v1-signing-enabled true \
  --v2-signing-enabled true \
  --out "$OUT_APK" \
  "$ALIGNED_APK"

echo "==> Verifying signed APK..."
"$BUILD_TOOLS/apksigner" verify --verbose "$OUT_APK" | head -n 12
"$BUILD_TOOLS/zipalign" -c 4 "$OUT_APK" && echo "zipalign OK"
ls -lh "$OUT_APK"
