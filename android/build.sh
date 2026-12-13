#!/usr/bin/env bash
# Vetra 安卓端构建脚本（纯命令行工具链，不依赖 Gradle）
set -e

SDK="${ANDROID_SDK:?请先设置 ANDROID_SDK 为你的 Android SDK 目录}"
BT="$SDK/build-tools/34.0.0"
JAR="$SDK/platforms/android-34/android.jar"
KS="${KS:-release.jks}"
KSPASS="${KSPASS:?请设置 KSPASS 为你的签名库密码}"

rm -rf build
mkdir -p build/gen build/classes build/dex

# 1. 资源编译与链接
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml \
  -o build/base.apk -R build/res.zip --java build/gen \
  --min-sdk-version 21 --target-sdk-version 34

# 2. Java 编译
javac -source 1.8 -target 1.8 -encoding UTF-8 \
  -bootclasspath "$JAR" -classpath "$JAR" -d build/classes \
  $(find src build/gen -name "*.java")

# 3. R8 混淆压缩
cat > build/rules.pro <<'EOF'
-keep class com.vetra.browser.MainActivity { *; }
-keep class com.vetra.browser.VetraApp { *; }
-dontwarn **
-repackageclasses 'v'
-allowaccessmodification
-overloadaggressively
EOF
java -cp "$BT/lib/d8.jar" com.android.tools.r8.R8 --release --min-api 21 \
  --lib "$JAR" --output build/dex --pg-conf build/rules.pro \
  $(find build/classes -name "*.class")

# 4. 合并 dex / 对齐 / 签名（v1+v2+v3）
cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q -j ../unsigned.apk classes.dex)
"$BT/zipalign" -f 4 build/unsigned.apk build/aligned.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KSPASS" --key-pass "pass:$KSPASS" \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out build/Vetra.apk build/aligned.apk
"$BT/apksigner" verify build/Vetra.apk

echo "OK -> build/Vetra.apk"
