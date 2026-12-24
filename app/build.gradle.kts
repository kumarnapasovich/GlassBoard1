plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.glassboard.keyboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.glassboard.keyboard"
        minSdk = 24
        targetSdk = 34
        versionCode = 14
        versionName = "0.10.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
