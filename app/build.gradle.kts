plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.shawady.vault.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.shawady.vault"
        minSdk = 29
        targetSdk = 35
        versionCode = 38
        versionName = "1.12.0"

        // Google OAuth client for Drive backup. Empty by default: the feature stays hidden until the
        // user creates the client in Google Cloud and rebuilds with -PK2_DRIVE_CLIENT_ID=... or puts
        // K2_DRIVE_CLIENT_ID=... in local.properties.
        val driveClientId = (project.findProperty("K2_DRIVE_CLIENT_ID") as String?)
            ?: System.getenv("K2_DRIVE_CLIENT_ID") ?: ""
        buildConfigField("String", "K2_DRIVE_CLIENT_ID", "\"$driveClientId\"")
        val driveScheme = if (driveClientId.isEmpty()) "com.shawady.vault.nooauth"
        else "com.googleusercontent.apps." + driveClientId.substringBefore(".apps.googleusercontent.com")
        manifestPlaceholders["driveRedirectScheme"] = driveScheme
    }

    // A stable signing key is required for in-app updates (Android only installs an update signed by the same key).
    // CI provides it through the K2_KEYSTORE_* environment variables; without them the default debug key is used.
    val ksPath = System.getenv("K2_KEYSTORE_FILE")
    signingConfigs {
        if (ksPath != null && file(ksPath).exists()) {
            create("k2") {
                storeFile = file(ksPath)
                storePassword = System.getenv("K2_KEYSTORE_PASSWORD")
                keyAlias = "k2pass"
                keyPassword = System.getenv("K2_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            signingConfigs.findByName("k2")?.let { signingConfig = it }
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-ui-preview"
        }
        release { isMinifyEnabled = false }
    }
    packaging {
        dex { useLegacyPackaging = true }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":vault-core"))
    implementation(project(":drive-backup"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
