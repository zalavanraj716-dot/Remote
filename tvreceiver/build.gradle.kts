plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.zalavanraj.remotetv"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.zalavanraj.remotetv"
        minSdk = 21
        targetSdk = 34
        versionCode = 8
        versionName = "1.5.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
}
