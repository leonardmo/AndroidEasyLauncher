plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

fun commits(): Int = runCatching {
    providers.exec { commandLine("git", "rev-list", "--count", "HEAD"); workingDir = rootDir }.standardOutput.asText.get().trim().toInt()
}.getOrDefault(1)

android {
    namespace = "de.einfach.start"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "de.einfach.start"
        minSdk = 31
        // MUST stay at 32: from 33 on, Android refuses BluetoothAdapter.enable()/disable(),
        // and the Hörgerät/Lautsprecher buttons would stop working.
        targetSdk = 32
        // Rises by itself: the number of commits. A device takes a new version only if this number is higher (Update.kt),
        // and scripts/release.sh publishes it as "v<number>". For a test: -PversionCode=5
        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: commits()
        versionName = versionCode.toString()
        ndk { abiFilters += "arm64-v8a" } // the telephone library is large, and all our devices are this kind
    }
    // The default layouts are the very files in /config, so there is only one copy of them.
    sourceSets["main"].assets.directories.add(rootProject.file("config").path)
    buildFeatures { compose = true }
    ndkVersion = "30.0.16248370"
    externalNativeBuild { ndkBuild { path = file("src/main/cpp/Android.mk") } }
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
    implementation(libs.media3.exoplayer) // films and live television: Android's own player cannot open what Arte sends
    implementation(libs.media3.hls)
    implementation(libs.linphone) // telephone over the landline; GPLv3 or commercial
    implementation(libs.livekit) // video calls of our own; Apache 2.0
    implementation(libs.okhttp) // their doorbell; the version LiveKit brings
    testImplementation(libs.junit)
    testImplementation(libs.json) // Android's own is only a stub in unit tests
}

// The tests read the layouts, so a changed layout has to run them again.
tasks.withType<Test>().configureEach { inputs.dir(rootProject.file("config")) }
