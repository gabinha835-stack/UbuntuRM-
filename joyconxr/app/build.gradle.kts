import java.net.URL

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.joyconxr"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.joyconxr"
        minSdk = 30            // Android 11
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
        // Moto G20 (Unisoc T700) é arm64-v8a; armeabi-v7a mantido por segurança.
        // só 64 bits: tira as bibliotecas nativas de 32 bits (OpenCV, MediaPipe) e diminui o APK quase pela metade
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    // Assinatura fixa (CI): usa a chave dos Secrets quando existir; senão, a chave de debug padrão.
    val ksPath = System.getenv("DAYLY_KEYSTORE")
    if (ksPath != null && file(ksPath).exists()) {
        signingConfigs {
            create("dayly") {
                storeFile = file(ksPath)
                storePassword = System.getenv("DAYLY_KS_PASS")
                keyAlias = System.getenv("DAYLY_KEY_ALIAS") ?: "dayly"
                keyPassword = System.getenv("DAYLY_KS_PASS")
            }
        }
        buildTypes {
            getByName("debug") { signingConfig = signingConfigs.getByName("dayly") }
            getByName("release") { signingConfig = signingConfigs.getByName("dayly") }
        }
    }
    sourceSets { getByName("main") { java.srcDir("../shared/java") } }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // CameraX
    val camerax = "1.3.4"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    // MediaPipe Tasks Vision: detecção de mãos em tempo real
    implementation("com.google.mediapipe:tasks-vision:0.10.14")

    // OpenCV oficial no Maven Central (>= 4.9.0)
    implementation("org.opencv:opencv:4.9.0")

    // Lua (LuaJ, Java puro) para os jogos .emrd
    implementation("org.luaj:luaj-jse:3.0.1")

    // Shizuku: acesso de shell (ADB) sem root, usado para ler dispositivos de entrada
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")

    testImplementation("junit:junit:4.13.2")
}


// Baixa o modelo oficial de hand landmark para incluí-lo nos assets do APK.
val handLandmarkerModel = layout.projectDirectory.file("src/main/assets/hand_landmarker.task")
val downloadHandLandmarkerModel by tasks.registering {
    outputs.file(handLandmarkerModel)
    doLast {
        if (!handLandmarkerModel.asFile.exists()) {
            handLandmarkerModel.asFile.parentFile.mkdirs()
            URL("https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task").openStream().use { input ->
                handLandmarkerModel.asFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
    }
}
tasks.named("preBuild").configure { dependsOn(downloadHandLandmarkerModel) }
