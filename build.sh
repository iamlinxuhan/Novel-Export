#!/data/data/com.termux/files/usr/bin/bash
# 书旗导出 APK 构建脚本（Termux + 手搓工具链，不依赖 Gradle）
set -e

export PATH=/data/data/com.termux/files/usr/bin:$PATH
export LD_LIBRARY_PATH=/data/data/com.termux/files/usr/lib

ROOT="$(cd "$(dirname "$0")" && pwd)"
JAR="${ANDROID_JAR:-/data/local/tmp/apkbuild/sdk/android-9/android.jar}"
OUT="$ROOT/build"
KEYSTORE="$ROOT/debug.keystore"

echo "== 清理 =="
rm -rf "$OUT"
mkdir -p "$OUT/obj" "$OUT/dex"

echo "== 生成图标 =="
python3 "$ROOT/tools/make_icon.py" "$ROOT/res/mipmap-xxxhdpi/ic_launcher.png"

echo "== aapt 打包资源 =="
aapt package -f -M "$ROOT/AndroidManifest.xml" -S "$ROOT/res" -I "$JAR" -F "$OUT/app.unsigned.apk"

echo "== javac 编译 =="
cd "$ROOT"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$JAR" \
      -d "$OUT/obj" $(find src -name '*.java')

echo "== d8 转 dex =="
cd "$OUT"
d8 --min-api 21 --lib "$JAR" --output dex $(find obj -name '*.class')
ls -la dex

echo "== 写入 classes.dex =="
python3 - "$OUT/app.unsigned.apk" "$OUT/dex/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(dex, 'classes.dex')
print("classes.dex appended")
PY

echo "== zipalign =="
zipalign -f 4 "$OUT/app.unsigned.apk" "$OUT/app.aligned.apk"

echo "== 签名 =="
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -alias debug \
    -storepass android -keypass android -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Shuqi Export, OU=Dev, O=Dev, L=Beijing, ST=Beijing, C=CN" >/dev/null 2>&1
fi
apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/shuqi-export.apk" "$OUT/app.aligned.apk"

echo "== 校验 =="
apksigner verify -v "$OUT/shuqi-export.apk" | head -6
ls -la "$OUT/shuqi-export.apk"
echo "OK: $OUT/shuqi-export.apk"
