plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Keep the shipped provider path independent of the optional WebKit experiments.
fun webFlag(name: String) = providers.gradleProperty("chuan.$name").orNull == "true"
val warmUp = webFlag("warmUp")
val traceNavigation = webFlag("traceNavigation")
val nextWebKit = webFlag("nextWebKit") || warmUp || traceNavigation
val disableScriptPause = providers.gradleProperty("chuan.disableScriptPause").orNull
    ?.split(',')?.map(String::trim)?.distinct().orEmpty()
require(disableScriptPause.all { it in setOf("ig", "x", "xhs", "dy") }) {
    "chuan.disableScriptPause takes comma-separated site IDs: ig,x,xhs,dy"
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
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("boolean", "WARM_UP", warmUp.toString())
        buildConfigField("boolean", "TRACE_NAVIGATION", traceNavigation.toString())
        buildConfigField("boolean", "LIMIT_LOW_RAM", webFlag("limitLowRam").toString())
        buildConfigField("boolean", "RECOVER_RENDERER", webFlag("recoverRenderer").toString())
        buildConfigField("String", "DISABLE_SCRIPT_PAUSE", "\"${disableScriptPause.joinToString(",")}\"")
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
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // Only the debug browser gets the offline carousel examples. No site endpoints or credentials.
    sourceSets["debug"].assets.srcDir(rootProject.file("../preview/src/fixtures/carousel"))
    for (variant in listOf("debug", "preview")) {
        sourceSets[variant].java.srcDir("src/viewer/kotlin")
    }
    sourceSets["main"].java.srcDir(if (nextWebKit) "src/nextWebKit/kotlin" else "src/stableWebKit/kotlin")
    if (nextWebKit) sourceSets["test"].java.srcDir("src/testNextWebKit/kotlin")
    testOptions { unitTests.isIncludeAndroidResources = true }
}

ksp { arg("room.schemaLocation", file("schemas").path) }

dependencies {
    implementation(project(":shared"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui:1.8.2")
    implementation("androidx.webkit:webkit:" + if (nextWebKit) "1.16.0" else "1.12.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.tracing:tracing:1.3.0")
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    ksp("androidx.room:room-compiler:2.7.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.compose.ui:ui-test-junit4:1.8.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest:1.8.2")
}

tasks.withType<Test>().configureEach {
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
}

// Share the single-file UI without bundling node_modules or developer files.
abstract class StageOfflinePreview : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val html: RegularFileProperty

    @get:Input
    abstract val live: Property<Boolean>

    @get:OutputDirectory
    abstract val destination: DirectoryProperty

    @TaskAction
    fun stage() {
        val source = html.get().asFile
        val target = destination.file(source.name).get().asFile
        if (live.get()) {
            // The live shell accepts images only from X's image CDN. Scripts stay local.
            target.parentFile.mkdirs()
            target.writeText(source.readText().replace("img-src data: blob:;", "img-src data: blob: https://pbs.twimg.com;"))
        } else source.copyTo(target, overwrite = true)
    }
}

for (kind in listOf("preview", "debug")) {
    androidComponents.onVariants(androidComponents.selector().withBuildType(kind)) { variant ->
        val task = if (kind == "preview") "stageOfflinePreview" else "stageLiveShell"
        val shell = tasks.register<StageOfflinePreview>(task) {
            html.set(rootProject.layout.projectDirectory.file("../preview/Chuan-Brand.html"))
            live.set(kind == "debug")
        }
        variant.sources.assets?.addGeneratedSourceDirectory(shell, StageOfflinePreview::destination)
    }
}
