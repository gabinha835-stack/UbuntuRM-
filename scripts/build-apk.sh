#!/usr/bin/env bash
# Gera o APK debug. Uso no Codespace: bash scripts/build-apk.sh
set -euo pipefail
cd "$(dirname "$0")/.."

export ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"

if [ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]; then
  echo ">> Instalando Android SDK..."
  mkdir -p "$ANDROID_HOME/cmdline-tools"
  curl -fsSL -o /tmp/cmdtools.zip https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
  unzip -q -o /tmp/cmdtools.zip -d "$ANDROID_HOME/cmdline-tools"
  mv "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
fi
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
yes | sdkmanager --licenses >/dev/null || true
sdkmanager "platform-tools" "platforms;android-36" "build-tools;36.0.0"

echo "sdk.dir=$ANDROID_HOME" > android/local.properties

npm install
npm run build
npx cap sync android
(cd android && ./gradlew assembleDebug)

cp android/app/build/outputs/apk/debug/app-debug.apk ./financiamento-lojas.apk
echo ">> Pronto: financiamento-lojas.apk (clique com o botão direito no arquivo > Download)"
