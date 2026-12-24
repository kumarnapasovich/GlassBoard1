plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.glassboard.keyboard"
    // 0.20.0 Smart Typing: phrase prediction, personal dictionary and undo correction.
    compileSdk = 35

    defaultConfig {
        applicationId = "com.glassboard.keyboard"
        minSdk = 24
        targetSdk = 34
        versionCode = 29
        versionName = "0.20.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
