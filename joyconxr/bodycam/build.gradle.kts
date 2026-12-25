import java.net.URL

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.joyconxr.body"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.joyconxr.body"
        minSdk = 30
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
        // só 64 bits: tira as bibliotecas nativas de 32 bits (OpenCV, MediaPipe) e diminui o APK quase pela metade
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    buildTypes { release { isMinifyEnabled = false } }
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
    val camerax = "1.3.4"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("com.google.mediapipe:tasks-vision:0.10.14")
    // câmeras USB (UVC) sem root
    implementation("com.herohan:UVCAndroid:1.0.12")
}

// Modelos oficiais de pose: "lite" (rápido, padrão) e "full" (mais preciso, mais lento)
val poseModels = listOf("lite", "full")
val downloadPoseModel by tasks.registering {
    val files = poseModels.map { layout.projectDirectory.file("src/main/assets/pose_landmarker_$it.task") }
    outputs.files(files)
    doLast {
        poseModels.forEachIndexed { n, name ->
            val dst = files[n].asFile
            if (!dst.exists()) {
                dst.parentFile.mkdirs()
                URL("https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_$name/float16/latest/pose_landmarker_$name.task").openStream().use { i ->
                    dst.outputStream().use { o -> i.copyTo(o) }
                }
            }
        }
    }
}
tasks.named("preBuild").configure { dependsOn(downloadPoseModel) }
