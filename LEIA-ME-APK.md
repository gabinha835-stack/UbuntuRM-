# Gerar o APK

## Opção 0 — GitHub Codespaces
1. Suba esta pasta para um repositório no GitHub.
2. **Code > Codespaces > Create codespace on main** (o APK já começa a ser gerado sozinho na criação).
3. Se precisar gerar de novo: `bash scripts/build-apk.sh`
4. Clique com o botão direito em `financiamento-lojas.apk` no explorador de arquivos > **Download**.

## Opção 1 — GitHub Actions (sem instalar nada)
1. Suba esta pasta para um repositório no GitHub.
2. Aba **Actions** → **Build APK** → **Run workflow**.
3. Ao terminar, baixe o artefato `financiamento-lojas-apk` (contém `app-debug.apk`).

## Opção 2 — Android Studio
```
npm install
npm run build:android
npx cap open android   # Build > Build APK(s)
```
