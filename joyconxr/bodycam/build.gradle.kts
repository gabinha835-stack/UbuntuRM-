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
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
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
}

// Modelo oficial de pose (versão "full": mais preciso que o "lite"; ~9 MB)
val poseModel = layout.projectDirectory.file("src/main/assets/pose_landmarker_full.task")
val downloadPoseModel by tasks.registering {
    outputs.file(poseModel)
    doLast {
        if (!poseModel.asFile.exists()) {
            poseModel.asFile.parentFile.mkdirs()
            URL("https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_full/float16/latest/pose_landmarker_full.task").openStream().use { i ->
                poseModel.asFile.outputStream().use { o -> i.copyTo(o) }
            }
        }
    }
}
tasks.named("preBuild").configure { dependsOn(downloadPoseModel) }
