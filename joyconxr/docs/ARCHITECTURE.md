# JoyconXR — Arquitetura e limitações reais

## Módulos (pacote `com.joyconxr`)

| Pacote / classe | Responsabilidade | Estado |
|---|---|---|
| `core/Quaternion`, `core/Vec3` | Matemática de rotação | implementado |
| `core/MadgwickFilter` | Orientação 3DoF (IMU 6 eixos) | implementado |
| `bluetooth/JoyConProtocol` | Parser dos reports HID 0x30, comandos de saída | implementado |
| `bluetooth/JoyConTransport` | Interface de transporte (como os bytes HID chegam) | implementado |
| `bluetooth/BluetoothManager` | Descoberta/pareamento, identificação L/R | próxima etapa |
| `sensors/JoyConSensorManager` | Transporte → estado (IMU, botões, sticks) → filtro | implementado |
| `vision/ColorTrackingEngine` | HSV + OpenCV, X/Y, raio, profundidade | implementado |
| `tracking/MotionTrackingEngine` | Bias do giroscópio, dead-reckoning curto | próxima etapa |
| `tracking/TrackingFusion` | Une orientação IMU + posição visual, com qualidade | implementado |
| `VirtualController3D`, `VRRenderer` (OpenGL ES) | Modelos 3D e render estéreo | próxima etapa |
| `CalibrationManager` + UI | Assistente de 8 passos | próxima etapa |

## Limitações que afetam o projeto (importante)

### 1. IMU do Joy-Con no Android sem root
O Joy-Con só envia giroscópio/acelerômetro depois de receber comandos proprietários
(subcomando `0x40` habilita IMU, `0x03` muda o modo para report `0x30`), e esses
comandos precisam ir como *output reports* HID cruas.

O Android expõe o Joy-Con como gamepad comum: botões e sticks chegam por
`InputDevice`/`MotionEvent`, mas **a API pública não permite enviar/receber
reports HID crus** (a API `BluetoothHidHost` é oculta/privilegiada; `BluetoothHidDevice`
é só para o celular fingir ser um dispositivo HID). Sem IMU não há 3DoF do controle.

Caminhos reais, em ordem de custo:

1. **Root** (ou Shizuku/ADB com acesso ao `/dev/hidraw*`): `HidrawTransport`.
2. **Ponte externa**: um PC/Raspberry Pi/outro dispositivo com Joy-Cons pareados
   (Linux com `hid-nintendo`, ou `joycon-python`) que reenvia os reports 0x30 por UDP
   para o celular: `UdpBridgeTransport` (o celular fica só como renderizador).
3. **Sem IMU**: apenas botões/sticks via `InputDevice` + color tracking visual
   (orientação do controle fica indisponível ou limitada ao que a câmera consegue ver).

O código separa o transporte do resto, então os caminhos 1 e 2 plugam sem mexer
no parser, no Madgwick ou na fusão. Nenhum transporte "simulado" é entregue como se funcionasse.

### 2. Posição 6DoF
- Dupla integração do acelerômetro de um Joy-Con deriva em segundos (erro quadrático
  no tempo). Por isso o IMU **não** é usado para posição absoluta.
- A posição vem do color tracking (X/Y na imagem, Z por tamanho aparente do marcador).
  Z exige o diâmetro físico real do marcador e a focal da câmera, medidos na calibração.
- `TrackingFusion` marca cada posição com `PositionQuality`:
  `VISUAL` (visto agora), `HELD` (visto há poucos ms, mantida), `NONE` (sem referência).
  Em `NONE` a UI não deve apresentar a posição como absoluta.
- Com a câmera traseira de um celular em VR Box, o campo de visão limita onde as mãos
  são vistas (mãos à frente do rosto). Fora do campo, só orientação.

### 3. Cor dos Joy-Cons
Rastreio por cor é sensível a iluminação e a objetos da mesma cor no cenário.
Joy-Cons têm pouca área colorida; o rastreio melhora muito com um marcador esférico
colorido (bola/LED difuso) preso ao controle. A calibração de cor (HSV) é feita
tocando no objeto na prévia da câmera.

### 4. APK
O ambiente onde o código foi gerado não tem Android SDK/Gradle rodando; o APK precisa
ser compilado por você com Android Studio ou `./gradlew assembleDebug`.
Ver `README.md`.
