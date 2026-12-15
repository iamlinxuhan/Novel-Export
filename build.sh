#!/data/data/com.termux/files/usr/bin/bash
set -e
export PATH=/data/data/com.termux/files/usr/bin:$PATH
export LD_LIBRARY_PATH=/data/data/com.termux/files/usr/lib
ROOT="$(cd "$(dirname "$0")" && pwd)"
JAR="${ANDROID_JAR:-/data/local/tmp/apkbuild/sdk/android-9/android.jar}"
OUT="$ROOT/build"
KEYSTORE="$ROOT/debug.keystore"
rm -rf "$OUT"; mkdir -p "$OUT/obj" "$OUT/dex"
python3 "$ROOT/tools/make_icon.py" "$ROOT/res/mipmap-xxxhdpi/ic_launcher.png"
aapt package -f -M "$ROOT/AndroidManifest.xml" -S "$ROOT/res" -I "$JAR" -F "$OUT/app.unsigned.apk"
cd "$ROOT"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$JAR" -d "$OUT/obj" $(find src -name '*.java')
cd "$OUT"
d8 --min-api 21 --lib "$JAR" --output dex $(find obj -name '*.class')
python3 - "$OUT/app.unsigned.apk" "$OUT/dex/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(dex, 'classes.dex')
PY
zipalign -f 4 "$OUT/app.unsigned.apk" "$OUT/app.aligned.apk"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -alias debug -storepass android -keypass android \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Novel Reader, OU=Dev, O=Dev, L=Beijing, C=CN" >/dev/null 2>&1
fi
apksigner sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android --out "$OUT/小说阅读.apk" "$OUT/app.aligned.apk"
apksigner verify "$OUT/小说阅读.apk" | head -2
ls -la "$OUT/小说阅读.apk"
