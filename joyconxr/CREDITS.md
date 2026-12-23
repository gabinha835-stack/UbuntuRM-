# Créditos e licenças — Dayly

Dayly e Dayly Body são projetos independentes criados por **Gabinha**.
Não têm vínculo com Nintendo, Beat Games (Beat Saber), VRChat, Google/YouTube ou qualquer outra empresa citada.
"Joy-Con" e "Nintendo Switch" são marcas da Nintendo; "Beat Saber" é marca da Beat Games; "VRChat" é marca da VRChat Inc.
Esses nomes aparecem apenas para dizer com o que o app é compatível ou parecido.

## Arte e conteúdo
| Item | Autor / fonte | Licença |
|---|---|---|
| Modelo 3D do controle (`game_controller.glb`) | Gabinha (feito a partir de desenho de referência dela) | autoral |
| Sala 360° (`env/sala.jpg`) | **PREENCHER**: endereço da página, autor e licença (guarde uma captura da página) | **PREENCHER** (esperado: CC0 / domínio público) |
| Vídeo de abertura (`res/raw/intro.mp4`) | fornecido por Gabinha | autoral (confirmar) |
| Jogo de sabres ("Day Saber") | Gabinha | autoral |
| Modelo de pose e de mãos do MediaPipe | Google (baixados no build) | Apache 2.0 |

## Bibliotecas
| Biblioteca | Autor | Licença |
|---|---|---|
| AndroidX (Core KTX, AppCompat, CameraX) | Google / Android Open Source Project | Apache 2.0 |
| Kotlin e kotlinx.coroutines | JetBrains | Apache 2.0 |
| MediaPipe Tasks Vision 0.10.14 | Google | Apache 2.0 |
| OpenCV 4.9.0 | OpenCV team | Apache 2.0 |
| Shizuku API 13.1.5 | RikkaApps | Apache 2.0 |
| UVCAndroid 1.0.12 (só no Dayly Body) | shiyinghan (baseada em UVCCamera, de saki4510t, e libuvc) | Apache 2.0 |

## Algoritmos, formatos e protocolos
- Filtro de orientação **Madgwick** (S. O. H. Madgwick).
- **glTF/GLB** (Khronos Group) e **VRM** (VRM Consortium) para modelos 3D.
- **MQTT 3.1.1** (OASIS) para o modo online e o rastreio de corpo, usando brokers públicos
  (HiveMQ, Eclipse Mosquitto e EMQX). O conteúdo é criptografado com AES-GCM; os brokers só veem o tópico (um hash) e o tamanho dos pacotes.

## Privacidade (resumo)
- O app usa **câmera** (rastreio), **microfone** (só se você ligar na gravação de tela), **Bluetooth** (controles) e **rede** (modo online e Dayly Body).
- As contas são **locais**, no seu aparelho; não há servidor do Dayly. Backups ficam num arquivo que você guarda.
- Vídeos gravados vão para a pasta Filmes/Dayly do seu aparelho.
