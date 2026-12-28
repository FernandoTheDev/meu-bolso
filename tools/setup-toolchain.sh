#!/usr/bin/env bash
# Baixa o necessário para compilar num clone limpo (Linux x86_64):
# JDK 17 (Temurin) e as duas peças do Android SDK que o build usa
# (build-tools 34 e platform android-34), direto dos zips oficiais.
# Tudo vai para .cache/toolchain/, fora do Git. Se você já tem JDK 17 e
# SDK instalados, não precisa rodar isto: basta exportar JAVA_HOME e
# ANDROID_SDK_ROOT (ou ANDROID_HOME) antes do ./build.sh.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CACHE="$ROOT/.cache/toolchain"
mkdir -p "$CACHE/downloads"

for cmd in curl unzip tar; do
  command -v "$cmd" >/dev/null || { echo "falta o comando: $cmd" >&2; exit 1; }
done

if [ ! -x "$CACHE/jdk/bin/java" ]; then
  echo "Baixando JDK 17 (Temurin)..."
  curl -fsSL --retry 3 -o "$CACHE/downloads/jdk17.tar.gz" \
    "https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse"
  mkdir -p "$CACHE/jdk-tmp"
  tar -xzf "$CACHE/downloads/jdk17.tar.gz" -C "$CACHE/jdk-tmp" --strip-components=1
  mv "$CACHE/jdk-tmp" "$CACHE/jdk"
fi

SDK="$CACHE/android-sdk"
if [ ! -x "$SDK/build-tools/34.0.0/aapt2" ]; then
  echo "Baixando Android build-tools 34..."
  curl -fsSL --retry 3 -o "$CACHE/downloads/build-tools34.zip" \
    "https://dl.google.com/android/repository/build-tools_r34-linux.zip"
  rm -rf "$CACHE/downloads/build-tools-extract"
  unzip -q "$CACHE/downloads/build-tools34.zip" -d "$CACHE/downloads/build-tools-extract"
  mkdir -p "$SDK/build-tools"
  rm -rf "$SDK/build-tools/34.0.0"
  mv "$CACHE/downloads/build-tools-extract/android-14" "$SDK/build-tools/34.0.0"
fi

if [ ! -f "$SDK/platforms/android-34/android.jar" ]; then
  echo "Baixando Android platform 34..."
  curl -fsSL --retry 3 -o "$CACHE/downloads/platform34.zip" \
    "https://dl.google.com/android/repository/platform-34-ext7_r03.zip"
  mkdir -p "$SDK/platforms"
  rm -rf "$SDK/platforms/android-34"
  unzip -q "$CACHE/downloads/platform34.zip" -d "$SDK/platforms"
fi

echo
echo "Toolchain pronta em $CACHE"
echo "Agora rode: ./build.sh"
