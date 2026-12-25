plugins { alias(libs.plugins.android.application) }

android {
    namespace = "de.einfach.videotest"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "de.einfach.videotest"
        minSdk = 31
        targetSdk = 32 // like the launcher, so that Android treats both the same
        versionCode = 1
        versionName = "1.0"
        ndk { abiFilters += "arm64-v8a" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { disable += "ExpiredTargetSdkVersion" }
}

dependencies {
    implementation("io.livekit:livekit-android:2.32.0") // Apache 2.0
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0") // the one LiveKit brings
}
