import java.util.Properties

plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.compose)
    alias(libs.plugins.gms)
}

val key = Properties().apply { rootProject.file("key.properties").inputStream().use(::load) }

android {
    namespace = "com.stacq.ptu"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "com.stacq.ptu"
        minSdk = 26
        targetSdk = 37
        // The Cloudflare file server. Empty until it is deployed.
        buildConfigField("String", "FILES", "\"${providers.gradleProperty("stacq.files").getOrElse("")}\"")
        versionCode = 35
        versionName = "3.5"
        // Real phones, and the test phone on a computer.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    signingConfigs {
        create("stacq") {
            storeFile = rootProject.file(key.getProperty("storeFile"))
            storePassword = key.getProperty("password")
            keyAlias = key.getProperty("keyAlias")
            keyPassword = key.getProperty("password")
        }
    }
    buildTypes {
        // One key for both: Google sign-in only works for registered keys.
        debug { signingConfig = signingConfigs.getByName("stacq") }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("stacq")
        }
    }
    // Smaller to download, as the file gets passed around.
    packaging { jniLibs { useLegacyPackaging = true } }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.foundation)
    implementation(libs.ui)
    implementation(libs.activity)
    implementation(libs.core)
    implementation(libs.backdrop)
    implementation(libs.shapes)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.credentials)
    implementation(libs.credentials.play)
    implementation(libs.googleid)
    implementation(libs.coroutines.play)
    // Reads the text of papers on the phone itself.
    releaseImplementation(libs.mlkit)
    // The test phone has no store to fetch the reader from, so test builds bring their own.
    debugImplementation(libs.mlkitWhole)
    implementation(libs.gmsbase)
    // Scans paper with the camera.
    implementation(libs.scanner)
    testImplementation(libs.junit)
    // Android's own is only a shell in tests.
    testImplementation(libs.json)
}
