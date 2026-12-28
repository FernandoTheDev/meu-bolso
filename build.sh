#!/usr/bin/env bash
# Compila o APK sem Gradle: aapt2 + javac + d8 + zipalign + apksigner.
#
# Num clone limpo (Linux x86_64):
#   ./tools/setup-toolchain.sh   # baixa JDK 17 + Android SDK para .cache/
#   ./build.sh                   # gera build/meu-bolso.apk
#
# Quem já tem JDK 17 e SDK pode pular o setup e exportar JAVA_HOME e
# ANDROID_SDK_ROOT (ou ANDROID_HOME). Variáveis opcionais:
#   KEYSTORE  keystore de assinatura (padrão: debug gerada em .cache/)
#   OUT_APK   caminho do APK final (padrão: build/meu-bolso.apk)
set -euo pipefail

APP="$(cd "$(dirname "$0")" && pwd)"
CACHE="$APP/.cache"

# Toolchain: ambiente primeiro, depois a cópia local do setup.
JAVA_HOME="${JAVA_HOME:-$CACHE/toolchain/jdk}"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$CACHE/toolchain/android-sdk}}"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
OUT="${OUT_APK:-$APP/build/meu-bolso.apk}"

if [ ! -x "$JAVA_HOME/bin/javac" ] || [ ! -x "$BT/aapt2" ] || [ ! -f "$ANDROID_JAR" ]; then
  echo "Toolchain não encontrada." >&2
  echo "Rode ./tools/setup-toolchain.sh ou exporte JAVA_HOME e ANDROID_SDK_ROOT." >&2
  exit 1
fi
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

# Assets binários vêm codificados no repositório; restaura e confere hash.
"$APP/tools/prepare-assets.sh" >/dev/null

# Assinatura de debug: gera uma keystore local se não houver uma indicada.
# Ela fica fora do Git. Quem distribui o app deve usar a própria chave.
KEYSTORE="${KEYSTORE:-$CACHE/debug.keystore}"
if [ ! -f "$KEYSTORE" ]; then
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
  echo "Keystore de debug gerada em $KEYSTORE"
fi

# Versão vem do manifest, para não ter dois lugares para atualizar.
VERSION_CODE="$(grep -o 'android:versionCode="[0-9]*"' "$APP/AndroidManifest.xml" | grep -o '[0-9]*')"
VERSION_NAME="$(grep -o 'android:versionName="[^"]*"' "$APP/AndroidManifest.xml" | cut -d'"' -f2)"

rm -rf "$APP/build/gen" "$APP/build/classes" "$APP/build/dex" "$APP/build/res"
mkdir -p "$APP/build/gen" "$APP/build/classes" "$APP/build/dex" "$APP/build/res" "$(dirname "$OUT")"

"$BT/aapt2" compile --dir "$APP/res" -o "$APP/build/res/compiled.zip"

"$BT/aapt2" link \
  -o "$APP/build/unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$APP/AndroidManifest.xml" \
  -A "$APP/assets" \
  --java "$APP/build/gen" \
  --min-sdk-version 24 \
  --target-sdk-version 34 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  "$APP/build/res/compiled.zip"

find "$APP/src" "$APP/build/gen" -name '*.java' > "$APP/build/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$ANDROID_JAR" \
  -d "$APP/build/classes" @"$APP/build/sources.txt"

"$BT/d8" --lib "$ANDROID_JAR" --min-api 24 \
  --output "$APP/build/dex" $(find "$APP/build/classes" -name '*.class')

cp "$APP/build/unsigned.apk" "$APP/build/with-dex.apk"
(cd "$APP/build/dex" && zip -q "$APP/build/with-dex.apk" classes.dex)

"$BT/zipalign" -f -p 4 "$APP/build/with-dex.apk" "$APP/build/aligned.apk"
"$BT/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --out "$OUT" \
  "$APP/build/aligned.apk"

echo "APK: $OUT"
ls -l "$OUT"
"$BT/apksigner" verify --verbose "$OUT" | head -5
"$BT/aapt2" dump badging "$OUT" | head -3
