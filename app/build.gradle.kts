plugins {
    id("com.android.application")
}

// GitHub Actions supplies the next semantic version after inspecting the latest
// successfully published release tag. These defaults keep local builds usable.
val appVersionName = System.getenv("ANDROID_VERSION_NAME") ?: "1.0.1"
val appVersionCode = System.getenv("ANDROID_VERSION_CODE")?.toIntOrNull() ?: 2

android {
    namespace = "dev.clearshield.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.clearshield.android"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.13.0")

    testImplementation("junit:junit:4.13.2")
}
