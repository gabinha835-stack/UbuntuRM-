# JoyconXR

Joy-Cons como controles 6DoF em VR/MR no Android (VR Box). Leia `docs/ARCHITECTURE.md`
antes: ele explica o que funciona, o que depende de root/ponte externa e por que.

## Estado desta entrega (etapa 1)

Implementado (não compilado neste ambiente, sem Android SDK): matemática de
quaternions, Madgwick, parser do protocolo HID dos Joy-Cons, SensorManager,
color tracking com OpenCV, fusão com qualidade de posição.

Ainda não escrito: BluetoothManager, transportes (hidraw/UDP), MotionTrackingEngine,
VirtualController3D, VRRenderer (OpenGL ES), CalibrationManager e a UI/MainActivity.
O manifest já referencia `.MainActivity`, então o projeto só compila depois da próxima etapa.

## Compilar (quando a etapa 2 estiver pronta)

    ./gradlew assembleDebug      # precisa de JDK 17 e Android SDK 34
    # APK: app/build/outputs/apk/debug/app-debug.apk

Dependências: CameraX 1.3.4, OpenCV 4.9.0 (Maven Central), coroutines.
