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
        versionCode = 18
        versionName = "0.15.0"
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
    // Leitor nativo offline: RAR4/RAR5, 7z, ZIP, TAR e filtros.
    implementation("me.zhanghai.android.libarchive:library:1.1.6")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
}


/**
 * The visual source of truth in GitHub is web-preview/hatchable.
 * Every Android build repackages that exact HTML/CSS/JS snapshot locally,
 * retaining a small native-only adapter and Content Security Policy.
 */
tasks.register("syncPandoraVisual") {
    doLast {
        val source = project.file("../web-preview/hatchable")
        val target = project.file("src/main/assets/pandora")
        require(source.isDirectory) { "Hatchable visual snapshot not found." }
        require(target.isDirectory || target.mkdirs()) { "Cannot prepare Android visual assets." }
        val shared = listOf(
            "app.js", "formats.js", "image-viewer.js", "layer-document.js", "layer-viewer.js", "layer-viewer.css", "image-editor-core.js", "image-editor.js", "image-editor.css",
            "style.css", "manifest.webmanifest"
        )
        for (name in shared) {
            val original = source.resolve(name)
            require(original.isFile) { "Missing visual source: $name" }
            original.copyTo(target.resolve(name), overwrite = true)
        }
        val input = source.resolve("index.html")
        require(input.isFile) { "Missing visual HTML." }
        val securedHead = """<head><meta http-equiv="Content-Security-Policy" content="default-src 'self' blob: data:; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' blob: data:; media-src 'self' blob: data:; connect-src 'self'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'"><meta charset="""
        val html = input.readText()
            .replace("<head><meta charset=", securedHead)
            .replace("href=\"/style.css\"", "href=\"/pandora/style.css\"")
            .replace("src=\"/formats.js\"", "src=\"/pandora/formats.js\"")
            .replace("src=\"/app.js\"", "src=\"/pandora/app.js\"")
            .replace("src=\"/image-viewer.js\"", "src=\"/pandora/image-viewer.js\"")
            .replace("src=\"/layer-document.js\"", "src=\"/pandora/layer-document.js\"")
            .replace("src=\"/layer-viewer.js\"", "src=\"/pandora/layer-viewer.js\"")
            .replace("href=\"/layer-viewer.css\"", "href=\"/pandora/layer-viewer.css\"")
            .replace("href=\"/image-editor.css\"", "href=\"/pandora/image-editor.css\"")
            .replace("src=\"/image-editor-core.js\"", "src=\"/pandora/image-editor-core.js\"")
            .replace("src=\"/image-editor.js\"", "src=\"/pandora/image-editor.js\"")
            .replace("</body></html>",
                "<script src=\"/pandora/android-adapter.js\" defer></script></body></html>")
        require(html.contains("android-adapter.js")) { "Cannot install native UI adapter." }
        target.resolve("index.html").writeText(html)
        // One source of truth for 20 format families: extract the JSON literal
        // from formats.js, also read by the Android native classifier.
        val formatsSource = source.resolve("formats.js").readText()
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
tasks.named("preBuild") { dependsOn("syncPandoraVisual") }
