// Copia os arquivos do MediaPipe Hands (wasm, modelo, js) para public/mediapipe/hands,
// para o app funcionar offline dentro do APK (sem depender de CDN).
import { cpSync, mkdirSync, existsSync, readdirSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const src = join(root, 'node_modules', '@mediapipe', 'hands');
const dst = join(root, 'public', 'mediapipe', 'hands');

if (!existsSync(src)) {
  console.error('Pacote @mediapipe/hands não encontrado. Rode "npm install" primeiro.');
  process.exit(1);
}
mkdirSync(dst, { recursive: true });
const keep = /\.(js|wasm|data|binarypb|tflite)$/;
let n = 0;
for (const f of readdirSync(src)) {
  if (keep.test(f)) { cpSync(join(src, f), join(dst, f)); n++; }
}
console.log(`MediaPipe Hands: ${n} arquivos copiados para public/mediapipe/hands`);
