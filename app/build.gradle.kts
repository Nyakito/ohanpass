import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Your own signing key, kept out of git (see README). Without it the debug key is used.
val signing = Properties().apply { rootProject.file("signing/signing.properties").takeIf { it.exists() }?.inputStream()?.use(::load) }

android {
    namespace = "com.ohansoftwares.ohanpass"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "com.ohansoftwares.ohanpass"
        minSdk = 29
        targetSdk = 36
        versionCode = 10
        versionName = "0.7.2"
    }
    signingConfigs {
        if (signing.isNotEmpty()) create("own") {
            storeFile = rootProject.file(signing.getProperty("store"))
            storePassword = signing.getProperty("password")
            keyAlias = signing.getProperty("alias")
            keyPassword = signing.getProperty("password")
        }
    }
    buildTypes {
        // One key for both, so a debug build installs over a release one while testing.
        debug { signingConfigs.findByName("own")?.let { signingConfig = it } }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("own") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources { excludes += setOf("META-INF/versions/**", "META-INF/*.kotlin_module") } }
}

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("com.google.zxing:core:3.5.3")
    // Autofill suggestions in the keyboard's strip (Android 11 and newer).
    implementation("androidx.autofill:autofill:1.3.0")
    // Passkeys: OhanPass as a credential provider (Android 14 and newer).
    implementation("androidx.credentials:credentials:1.6.0")
    // The camera, for scanning 2FA QR codes (as in OhanCam).
    val camera = "1.7.0"
    implementation("androidx.camera:camera-camera2:$camera")
    implementation("androidx.camera:camera-lifecycle:$camera")
    implementation("androidx.camera:camera-view:$camera")
}
