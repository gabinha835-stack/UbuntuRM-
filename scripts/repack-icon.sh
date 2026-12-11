#!/usr/bin/env bash
# Troca os ícones de um APK já compilado e assina de novo (sem Gradle/Maven).
# Uso: scripts/repack-icon.sh base.apk saida.apk
set -euo pipefail
BASE="$(realpath "$1")"
OUT="$(realpath -m "$2")"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

unzip -q "$BASE" -d "$WORK/apk"

# Remove a assinatura antiga
rm -f "$WORK"/apk/META-INF/*.SF "$WORK"/apk/META-INF/*.RSA "$WORK"/apk/META-INF/*.DSA \
      "$WORK"/apk/META-INF/*.EC "$WORK"/apk/META-INF/MANIFEST.MF

# Troca os ícones (legado, redondo e primeiro plano do ícone adaptativo)
count=0
for d in mdpi hdpi xhdpi xxhdpi xxxhdpi; do
  dir="$WORK/apk/res/mipmap-$d-v4"
  [ -d "$dir" ] || { echo "AVISO: $dir não existe"; continue; }
  for n in ic_launcher ic_launcher_round ic_launcher_foreground; do
    cp "$ROOT/icons/apk/$n-$d.png" "$dir/$n.png"
    count=$((count+1))
  done
done
echo "Ícones trocados: $count arquivos"
[ "$count" -ge 15 ] || { echo "ERRO: esperava 15 ícones"; exit 1; }

# Nome do app (aparece embaixo do ícone). Pode ser trocado com APP_NAME=... no workflow.
APP_NAME="${APP_NAME:-Guitar Hero 3 The Legend of Rock}"
python3 "$ROOT/scripts/rename-app.py" "$WORK/apk/resources.arsc" "$APP_NAME"

# Intro em vídeo: página local abre primeiro e depois vai para o site
cp "$ROOT/www/index.html" "$WORK/apk/assets/public/index.html"
cp "$ROOT/www/intro.mp4" "$WORK/apk/assets/public/intro.mp4"
python3 - "$WORK/apk/assets/capacitor.config.json" <<'PY'
import json,sys
p=sys.argv[1]; c=json.load(open(p)); c.get("server",{}).pop("url",None)
json.dump(c,open(p,"w")); print("server.url removido:", "url" not in c.get("server",{}))
PY

# Zip: resources.arsc precisa ficar SEM compressão (exigência do Android 11+)
( cd "$WORK/apk" && zip -q -X -0 "$WORK/unaligned.apk" resources.arsc \
  && zip -q -X -r "$WORK/unaligned.apk" . -x resources.arsc )

BT="${ANDROID_HOME:?ANDROID_HOME não definido}/build-tools/$(ls "$ANDROID_HOME/build-tools" | sort -V | tail -1)"
"$BT/zipalign" -p -f 4 "$WORK/unaligned.apk" "$WORK/aligned.apk"
"$BT/apksigner" sign --ks "$ROOT/scripts/debug.keystore" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias gh3debug --out "$OUT" "$WORK/aligned.apk"
"$BT/apksigner" verify --verbose "$OUT" | head -6
"$BT/aapt2" dump badging "$OUT" | grep -E "^(package|application-label|launchable-activity)" | cut -c1-160
echo "OK: $OUT"
