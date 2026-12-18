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
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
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

    // OpenCV oficial no Maven Central (>= 4.9.0)
    implementation("org.opencv:opencv:4.9.0")

    testImplementation("junit:junit:4.13.2")
}
