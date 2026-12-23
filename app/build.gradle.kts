plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "de.einfach.start"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "de.einfach.start"
        minSdk = 31
        // MUST stay at 32: from 33 on, Android refuses BluetoothAdapter.enable()/disable(),
        // and the Hörgerät/Lautsprecher buttons would stop working.
        targetSdk = 32
        versionCode = 1
        versionName = "1.0"
    }
    // The default layouts are the very files in /config, so there is only one copy of them.
    sourceSets["main"].assets.directories.add(rootProject.file("config").path)
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { disable += "ExpiredTargetSdkVersion" }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    testImplementation(libs.junit)
    testImplementation(libs.json) // Android's own is only a stub in unit tests
}
