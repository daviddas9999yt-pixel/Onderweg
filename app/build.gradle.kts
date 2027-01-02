plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "nl.onderweg.launcher"
    compileSdk = 35

    defaultConfig {
        applicationId = "nl.onderweg.launcher"
        minSdk = 26
        targetSdk = 35
        // Bij bouwen op GitHub komt het versienummer uit "Run workflow" (bijv. 3.6)
        // Alleen de processors van autoradio's; houdt de app klein ondanks de tekstherkenning
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        versionCode = (System.getenv("VERSION_CODE") ?: "65").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "6.5"
    }

    // Vaste sleutel bij bouwen op GitHub, zodat elke versie dezelfde handtekening heeft
    val vasteSleutel = System.getenv("ONDERWEG_KEYSTORE")
    signingConfigs {
        if (vasteSleutel != null) create("onderweg") {
            storeFile = file(vasteSleutel)
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            if (vasteSleutel != null) signingConfig = signingConfigs.getByName("onderweg")
        }
        release {
            isMinifyEnabled = false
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
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    // Pomp en kilometerstand lezen op de radio zelf (gratis, zonder internet) en de QR-code tekenen
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.zxing:core:3.5.3")
    // Radio: streams afspelen, ook op de achtergrond
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
}
