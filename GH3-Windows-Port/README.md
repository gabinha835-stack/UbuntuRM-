# GH3 Web para Windows

Este projeto cria um aplicativo Electron para Windows que reproduz a intro em vídeo e depois abre o GH3 Web.

## Antes de compilar

Coloque o vídeo de introdução fornecido pelo usuário neste caminho exato:

`assets/intro-guitar-hero.mp4`

O vídeo ainda precisa ser adicionado ao repositório. Sem ele, o aplicativo abre, mas a intro não será exibida.

## Testar localmente

Requer Node.js instalado.

```bash
npm install
npm start
```

## Gerar no Windows

```bash
npm run build:win
```

Os executáveis serão criados em `dist/`: instalador NSIS e versão portátil.

## Gerar pelo GitHub Actions

Depois de adicionar o vídeo em `assets/intro-guitar-hero.mp4`, crie e envie uma tag começando com `gh3-win-v`, por exemplo `gh3-win-v1.0.0`. O workflow compila no Windows e publica os EXEs em uma GitHub Release.

O jogo é carregado de https://gh3.thediaryofchris.net/index.html e precisa de internet. Este projeto não contém os arquivos originais do jogo.