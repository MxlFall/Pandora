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
        versionCode = 88
        versionName = "0.42"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("dev.ffmpegkit-maintained:ffmpeg-kit-min:8.1.7")
    // The maintained min POM omits this runtime requirement of FFmpegKit.
    implementation("com.arthenica:smart-exception-java:0.2.1")
    implementation("com.github.junrar:junrar:8.1.2")
    implementation("me.zhanghai.android.libarchive:library:1.1.6")
    implementation("net.lingala.zip4j:zip4j:2.11.5")
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation("org.tukaani:xz:1.10")
    implementation("com.caverock:androidsvg-aar:1.4")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("pl.droidsonroids.gif:android-gif-drawable:1.2.29")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("org.json:json:20240303")
    testImplementation("net.sf.kxml:kxml2:2.3.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
}


// Generate only the native catalogue. Never overwrite checked-in Android assets.
val catalogDir = layout.buildDirectory.dir("generated/pandoraCatalog")
android.sourceSets.getByName("main").assets.srcDir(catalogDir)
val generatePandoraCatalog by tasks.registering {
    val source = file("src/main/assets/pandora/formats.js")
    inputs.file(source)
    outputs.dir(catalogDir)
    doLast {
        val target = catalogDir.get().dir("pandora").asFile
        target.mkdirs()
        val formatsSource = source.readText()
        val marker = "const categories="
        val start = formatsSource.indexOf(marker)
        require(start >= 0) { "Pandora format catalogue marker not found." }
        val end = formatsSource.indexOf("\n const index=", start)
        require(end > start) { "Pandora format catalogue end marker not found." }
        val catalogue = formatsSource.substring(start + marker.length, end)
            .trim().removeSuffix(";")
        require(catalogue.startsWith("[") && catalogue.endsWith("]")) {
            "Pandora format catalogue is malformed."
        }
        target.resolve("formats.json").writeText(catalogue)
    }
}
// The stock WebView on our API 29 emulator cannot parse these operators.
// Catch the regression before packaging a shell with an empty home screen.
val verifyWebViewSyntax by tasks.registering {
    val scripts = fileTree("src/main/assets/pandora") { include("*.js") }
    inputs.files(scripts)
    doLast {
        scripts.forEach { file ->
            file.useLines { lines ->
                lines.forEachIndexed { index, line ->
                    require(!line.contains("?.") && !line.contains("??") && !line.contains(".at(") && !line.contains(".replaceAll(")) {
                        "${file.name}:${index + 1} uses syntax or a method unavailable on WebView 74"
                    }
                }
            }
        }
    }
}
tasks.named("preBuild") { dependsOn(generatePandoraCatalog, verifyWebViewSyntax) }
