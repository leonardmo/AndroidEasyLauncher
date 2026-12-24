plugins { alias(libs.plugins.android.application) }

android {
    namespace = "de.einfach.festnetztest"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "de.einfach.festnetztest"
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
    implementation("org.linphone:linphone-sdk-android:5.4.128") // GPLv3 or commercial
}
