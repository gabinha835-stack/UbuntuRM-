# UbuntuRM + Gabi6DOF

App de Realidade Mista (React + MediaPipe Hands) empacotado como APK com Capacitor.

## O que há de novo
- **Gabi6DOF** (`src/modules/Sensors/Gabi6DOF.ts`): rastreamento de posição (X/Y/Z) por sensores
  (acelerômetro + orientação), com zona morta, atrito, ZUPT e limite de ±1,5 m.
  As janelas ancoradas no espaço agora reagem a deslocamento (paralaxe + aproximação).
  Limitação: sem câmera a posição deriva; use "Recentralizar" quando precisar.
- **Offline**: MediaPipe vem dentro do app (nada de CDN).
- **Desempenho**: modelo de mãos "lite", ~30 fps de inferência e a interface só re-renderiza
  quando a pose muda de verdade.

## Gerar o APK
GitHub Actions: aba **Actions > Build APK UbuntuRM > Run workflow** (ou push na branch
`ubunturm-6dof`). O APK é publicado em **Releases > UbuntuRM APK (debug)**.

Local: `npm install && npm run build:android && npx cap open android`.
