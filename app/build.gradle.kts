plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val releaseKeystore = System.getenv("PANDORA_KEYSTORE_FILE")

android {
    signingConfigs {
        if (!releaseKeystore.isNullOrBlank()) {
            create("pandoraRelease") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("PANDORA_STORE_PASSWORD")
                keyAlias = System.getenv("PANDORA_KEY_ALIAS")
                keyPassword = System.getenv("PANDORA_KEY_PASSWORD")
            }
        }
    }
    namespace = "com.mxlfall.pandora"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mxlfall.pandora"
        minSdk = 29
        targetSdk = 35
        versionCode = 8
        versionName = "0.8.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (!releaseKeystore.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("pandoraRelease")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.webkit:webkit:1.12.1")
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
}
