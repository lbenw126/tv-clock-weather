#!/bin/bash
set -e

# 项目目录 = 脚本所在目录，拷到任何位置都能编译
PROJ="$(cd "$(dirname "$0")" && pwd)"

# 自动探测 Android SDK：环境变量优先，其次常见安装路径
if [ -n "$ANDROID_HOME" ] && [ -d "$ANDROID_HOME/build-tools" ]; then
  SDK="$ANDROID_HOME"
elif [ -n "$ANDROID_SDK_ROOT" ] && [ -d "$ANDROID_SDK_ROOT/build-tools" ]; then
  SDK="$ANDROID_SDK_ROOT"
elif [ -d "/opt/android-sdk/build-tools" ]; then
  SDK="/opt/android-sdk"
elif [ -d "$HOME/Android/Sdk/build-tools" ]; then
  SDK="$HOME/Android/Sdk"
else
  echo "错误：找不到 Android SDK，请设置 ANDROID_HOME 后重试" >&2
  exit 1
fi

# 自动选择 build-tools（优先 28.0.3，否则取版本号最高的）
if [ -d "$SDK/build-tools/28.0.3" ]; then
  BT="$SDK/build-tools/28.0.3"
else
  BT="$(find "$SDK/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)"
fi

# 自动选择 platform（优先 android-28，否则取版本号最高的）
if [ -f "$SDK/platforms/android-28/android.jar" ]; then
  AJAR="$SDK/platforms/android-28/android.jar"
else
  PLAT="$(find "$SDK/platforms" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)"
  AJAR="$PLAT/android.jar"
fi

# 校验工具链是否齐全
for tool in aapt2 d8 apksigner zipalign; do
  if [ ! -x "$BT/$tool" ]; then
    echo "错误：缺少构建工具 $BT/$tool" >&2
    exit 1
  fi
done
if [ ! -f "$AJAR" ]; then
  echo "错误：找不到 android.jar：$AJAR" >&2
  exit 1
fi

# 中间产物放系统临时目录，编译后自动清理，不污染项目
BUILD="$(mktemp -d "${TMPDIR:-/tmp}/tvclock-build.XXXXXX")"
trap 'rm -rf "$BUILD"' EXIT
OUT="$PROJ/TvClockWeather.apk"

mkdir -p "$BUILD/res-compiled" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"

echo "[1/6] 编译资源..."
"$BT/aapt2" compile --dir "$PROJ/res" -o "$BUILD/res-compiled/resources.zip"

echo "[2/6] 链接资源与清单..."
"$BT/aapt2" link \
  -o "$BUILD/base.apk" \
  -I "$AJAR" \
  --manifest "$PROJ/AndroidManifest.xml" \
  -R "$BUILD/res-compiled/resources.zip" \
  --java "$BUILD/gen" \
  --auto-add-overlay

echo "[3/6] 编译 Java 源码..."
javac -source 8 -target 8 -encoding UTF-8 -Xlint:-options \
  -cp "$AJAR" \
  -d "$BUILD/classes" \
  $PROJ/src/com/example/tvclockweather/*.java \
  "$BUILD/gen/com/example/tvclockweather/R.java"

echo "[4/6] 生成 DEX..."
"$BT/d8" --lib "$AJAR" --output "$BUILD/dex" \
  "$BUILD/classes/com/example/tvclockweather/"*.class

echo "[5/6] 打包并对齐..."
(cd "$BUILD/dex" && zip -q -u "$BUILD/base.apk" classes.dex)
"$BT/zipalign" -f -p 4 "$BUILD/base.apk" "$BUILD/aligned.apk"

echo "[6/6] 签名..."
rm -f "$BUILD/debug.jks"
keytool -genkeypair -keystore "$BUILD/debug.jks" \
  -storetype JKS -keyalg RSA -keysize 2048 \
  -storepass android -keypass android \
  -alias androiddebugkey \
  -dname "CN=Android Debug,O=Android,C=US" \
  -validity 10000 >/dev/null 2>&1
"$BT/apksigner" sign \
  --ks "$BUILD/debug.jks" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --out "$OUT" \
  "$BUILD/aligned.apk"

echo "完成：$OUT"
ls -lh "$OUT"
