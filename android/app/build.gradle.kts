plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

val repo = rootDir.parentFile
val webOutput = layout.buildDirectory.dir("web-assets")
val buildUi by tasks.registering(Exec::class) {
    workingDir(repo)
    inputs.files(repo.resolve("src"), repo.resolve("public"), repo.resolve("fixtures"),
        *listOf("package.json", "package-lock.json", "vite.config.ts", "index.html", "tsconfig.json").map(repo::resolve).toTypedArray())
    outputs.dir(webOutput)
    val npm = if (System.getProperty("os.name").startsWith("Windows")) "npm.cmd" else "npm"
    commandLine(npm, "run", "build:android")
}
val assetDir = layout.buildDirectory.dir("generated/web")
val syncUi by tasks.registering(Sync::class) {
    dependsOn(buildUi)
    from(webOutput)
    into(assetDir.map { it.dir("www") })
}

android {
    namespace = "app.chuan"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.chuan"
        minSdk = 28
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-alpha.1"
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        // Locally installable phone build. No demo data or WebView debugging.
        create("local") {
            initWith(getByName("release"))
            applicationIdSuffix = ".local"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    sourceSets["main"].assets.srcDir(assetDir)
    sourceSets["debug"].assets.srcDir(repo.resolve("fixtures"))
    sourceSets["test"].resources.srcDir(repo.resolve("fixtures"))
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { buildConfig = true }
}
tasks.named("preBuild") { dependsOn(syncUi) }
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
