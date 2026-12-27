plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "app.chuan"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.chuan.browser"
        minSdk = 28
        targetSdk = 35
        versionCode = 6
        versionName = "0.2.0-alpha.5"
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        // An isolated, offline launcher for the checked-in design preview.
        create("preview") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".preview"
            matchingFallbacks += "debug"
        }
        // Local phone build keeps the previous browser's package and signing configuration.
        create("browser") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
        create("local") {
            initWith(getByName("browser"))
            applicationIdSuffix = ".local"
            matchingFallbacks += "release"
        }
        release { applicationIdSuffix = ".release" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

ksp { arg("room.schemaLocation", file("schemas").path) }

dependencies {
    implementation(project(":shared"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui:1.8.2")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    ksp("androidx.room:room-compiler:2.7.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.compose.ui:ui-test-junit4:1.8.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.8.2")
}

tasks.withType<Test>().configureEach {
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
}

// Do not add the entire preview folder to assets. It also holds source code and npm's cache.
abstract class StageOfflinePreview : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val html: RegularFileProperty

    @get:OutputDirectory
    abstract val destination: DirectoryProperty

    @TaskAction
    fun stage() {
        val source = html.get().asFile
        source.copyTo(destination.file(source.name).get().asFile, overwrite = true)
    }
}

androidComponents.onVariants(androidComponents.selector().withBuildType("preview")) { variant ->
    val preview = tasks.register<StageOfflinePreview>("stageOfflinePreview") {
        html.set(rootProject.layout.projectDirectory.file("../preview/Chuan-Brand.html"))
    }
    variant.sources.assets?.addGeneratedSourceDirectory(preview, StageOfflinePreview::destination)
}
