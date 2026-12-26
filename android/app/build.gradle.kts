plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

val repo = rootDir.parentFile
fun webBundle(suffix: String, command: String, output: String): Provider<Directory> {
    val webOutput = layout.buildDirectory.dir(output)
    val build = tasks.register<Exec>("build" + suffix + "Ui") {
        workingDir(repo)
        inputs.files(repo.resolve("src"), repo.resolve("public"), repo.resolve("fixtures"),
            *listOf("package.json", "package-lock.json", "vite.config.ts", "index.html", "tsconfig.json").map(repo::resolve).toTypedArray())
        outputs.dir(webOutput)
        val npm = if (System.getProperty("os.name").startsWith("Windows")) "npm.cmd" else "npm"
        commandLine(npm, "run", command)
    }
    val assets = layout.buildDirectory.dir("generated/" + output)
    tasks.register<Sync>("sync" + suffix + "Ui") {
        dependsOn(build)
        from(webOutput)
        into(assets.map { it.dir("www") })
    }
    return assets
}

val readerAssets = webBundle("Reader", "build:reader:android", "web-assets")
val browserAssets = webBundle("Browser", "build:android", "browser-assets")

android {
    namespace = "app.chuan"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.chuan"
        manifestPlaceholders["entryActivity"] = "app.chuan.BrowserActivity"
        manifestPlaceholders["appName"] = "Chuan Browser"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-alpha.1"
    }
    buildTypes {
        debug { applicationIdSuffix = ".browser.debug" }
        release { applicationIdSuffix = ".browser.release" }
        create("reader") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".reader"
            manifestPlaceholders["entryActivity"] = "app.chuan.MainActivity"
            manifestPlaceholders["appName"] = "Chuan Reader"
            matchingFallbacks += "debug"
        }
        create("browser") {
            initWith(getByName("release"))
            applicationIdSuffix = ".browser"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
        // Locally installable phone build. No demo data or WebView debugging.
        create("local") {
            initWith(getByName("release"))
            applicationIdSuffix = ".browser.local"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    // The optional reader is a separate application. Only it gets the old extractor and fixtures.
    sourceSets["reader"].assets.srcDirs(readerAssets, repo.resolve("fixtures"))
    sourceSets["testReader"].resources.srcDir(repo.resolve("fixtures"))
    sourceSets["browser"].assets.srcDir(browserAssets)
    for (name in listOf("debug", "local", "release")) {
        sourceSets[name].java.srcDir("src/browser/kotlin")
        sourceSets[name].assets.srcDir(browserAssets)
        sourceSets["test" + name.replaceFirstChar { it.uppercase() }].java.srcDir("src/testBrowser/kotlin")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { buildConfig = true }
}
tasks.configureEach {
    when (name) {
        "preReaderBuild" -> dependsOn("syncReaderUi")
        "preDebugBuild", "preLocalBuild", "preReleaseBuild", "preBrowserBuild" -> dependsOn("syncBrowserUi")
    }
}

ksp { arg("room.schemaLocation", file("schemas").path) }

dependencies {
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    ksp("androidx.room:room-compiler:2.7.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250107")
}

tasks.withType<Test>().configureEach {
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
}
