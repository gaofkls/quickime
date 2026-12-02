#!/bin/bash
set -euo pipefail

ROOT="/Users/gao/my/project/shurufa"
SDK="/Users/gao/development/android-sdk"
BT="$SDK/build-tools/36.0.0"
ANDROID_JAR="$SDK/platforms/android-35/android.jar"
BUILD="$ROOT/build"
GEN="$BUILD/gen"
CLASSES="$BUILD/classes"
APK="$ROOT/quickime.apk"
KEYSTORE="$ROOT/quickime.jks"
STOREPASS="quickime123"

rm -rf "$BUILD"
mkdir -p "$GEN" "$CLASSES"

echo "[1/6] 编译资源..."
"$BT/aapt2" compile --dir "$ROOT/res" -o "$BUILD/res.zip"

echo "[2/6] 链接资源与清单..."
"$BT/aapt2" link \
  -o "$BUILD/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$ROOT/AndroidManifest.xml" \
  --java "$GEN" \
  -A "$ROOT/assets" \
  "$BUILD/res.zip"

echo "[3/6] 编译 Java..."
find "$ROOT/src" -name '*.java' > "$BUILD/sources.txt"
find "$GEN" -name '*.java' >> "$BUILD/sources.txt"
javac -source 8 -target 8 -encoding UTF-8 -cp "$ANDROID_JAR" -d "$CLASSES" @"$BUILD/sources.txt"

echo "[4/6] 生成 dex..."
find "$CLASSES" -name '*.class' > "$BUILD/classes.txt"
"$BT/d8" --lib "$ANDROID_JAR" --output "$CLASSES" @"$BUILD/classes.txt"

echo "[5/6] 打包并对齐..."
cp "$BUILD/base.apk" "$BUILD/unsigned.apk"
(cd "$CLASSES" && zip -q "$BUILD/unsigned.apk" classes*.dex)
"$BT/zipalign" -f 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"

echo "[6/6] 签名..."
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair \
    -keystore "$KEYSTORE" \
    -storepass "$STOREPASS" \
    -keypass "$STOREPASS" \
    -alias quickime \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=QuickIME, OU=Personal, O=Personal, L=Unknown, ST=Unknown, C=CN" >/dev/null 2>&1
fi
"$BT/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass "pass:$STOREPASS" \
  --key-pass "pass:$STOREPASS" \
  --out "$APK" \
  "$BUILD/aligned.apk"

echo "完成：$APK"
ls -lh "$APK"
