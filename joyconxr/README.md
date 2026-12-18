# JoyconXR

Joy-Cons como controles 6DoF em VR/MR no Android (VR Box). Leia `docs/ARCHITECTURE.md`
antes: ele explica o que funciona, o que depende de root/ponte externa e por que.

## Estado (etapa 2)

Compila no GitHub Actions e gera APK. **Nada foi testado em hardware** (celular + Joy-Cons).

Implementado: parser HID, Madgwick, SensorManager, transportes (ponte UDP e hidraw via root),
color tracking (OpenCV + CameraX), fusão com qualidade de posição, 4 modos, calibração em 8
passos com condições reais, renderer OpenGL ES (estéreo VR Box, 1ª/3ª pessoa, grade, eixos,
indicadores de posição/rotação), controles 3D com botões animados.

Pontos que podem precisar de ajuste no aparelho:
- Sinais/eixos do IMU de cada Joy-Con (esq/dir) e a orientação do modelo 3D.
- `/dev/hidraw*` só existe em alguns kernels; a ponte UDP (`tools/bridge`) é o caminho mais seguro.
- Sem correção de distorção de lente no modo VR BOX.
- Z por tamanho do marcador é impreciso sem esfera de diâmetro conhecido.

## APK

Cada push em `joyconxr/**` roda o Actions e publica `JoyconXR-debug.apk` na Release
`joyconxr-latest`. Local: `gradle assembleDebug` (JDK 17, Android SDK 34).

Ponte: `python3 tools/bridge/joycon_udp_bridge.py IP_DO_CELULAR` (Joy-Cons pareados no PC).
No app, Fonte = PONTE UDP.
