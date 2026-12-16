plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.jonaykb.kbteeth"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jonaykb.kbteeth"
        minSdk = 26
        targetSdk = 35
        versionCode = 14
        versionName = "0.10.0"
        // Número de build de GitHub Actions (-PbuildNumber); 0 en compilaciones locales.
        // El actualizador lo compara con el de la última release.
        buildConfigField("int", "BUILD_NUMBER", (findProperty("buildNumber") ?: "0").toString())
    }

    signingConfigs {
        // Clave fija en el repo: así cada APK (local o de CI) se puede instalar encima del anterior.
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.03.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    // Código QR: ZXing lo genera y el escáner de Play Services lo lee (sin permiso de cámara).
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
}
