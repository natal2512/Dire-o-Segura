plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "br.com.direcaosegura"
    compileSdk = 34
    defaultConfig {
        applicationId = "br.com.direcaosegura"
        minSdk = 26
        targetSdk = 34
        versionCode = 12
        versionName = "0.12.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    packaging { jniLibs { pickFirsts += "**/libjnidispatch.so" } }
    signingConfigs {
        create("dn") {
            storeFile = file("direcaosegura.jks")
            storePassword = "direcaosegura"
            keyAlias = "direcaosegura"
            keyPassword = "direcaosegura"
        }
    }
    signingConfigs.apply {
        val envKs = System.getenv("KEYSTORE_FILE")
        if (envKs != null) {
            create("store") {
                storeFile = file(envKs)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            // Etapa 1: assinado com a chave de debug. Troque por chave própria antes da Play Store.
            signingConfig = if (System.getenv("KEYSTORE_FILE") != null) signingConfigs.getByName("store") else signingConfigs.getByName("dn")
        }
        debug {
            signingConfig = signingConfigs.getByName("dn")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
}
dependencies {
    val camerax = "1.3.4"
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("com.alphacephei:vosk-android:0.3.47")
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation("androidx.lifecycle:lifecycle-service:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-video:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
}
