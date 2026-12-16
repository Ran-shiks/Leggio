plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktlint)
}

android {
    namespace = "app.leggio"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "app.leggio"
        minSdk = 26
        targetSdk = 35
        // A release build passes the tag version (-PappVersionName=1.0.0 -PappVersionCode=10000); otherwise the defaults.
        versionCode = (findProperty("appVersionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("appVersionName") as String?) ?: "0.1.0"
        testInstrumentationRunner = "app.leggio.test.LeggioTestRunner"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":data"))
    implementation(project(":server"))
    implementation(libs.coroutines.core)
    implementation(libs.zxing.core)
    implementation(libs.room.runtime)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.webkit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test)
    androidTestImplementation(libs.room.runtime)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.intents)
    androidTestImplementation(libs.androidx.test.uiautomator)
    // FixtureProvider (test APK) runs in the test package's own process, which needs its own copy of the Kotlin stdlib.
    androidTestImplementation(
        files(
            configurations
                .detachedConfiguration(
                    dependencies.create("org.jetbrains.kotlin:kotlin-stdlib:${libs.versions.kotlin.get()}"),
                ).apply { isTransitive = false },
        ),
    )
    debugImplementation(libs.compose.ui.test.manifest)
}

// Test fixtures (features/fixtures/generated, made by make_fixtures.py) become assets of the test APK under "fixtures/".
abstract class CopyTestFixtures : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val source: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val target = outputDir.get().asFile.resolve("fixtures")
        target.deleteRecursively()
        source.get().asFile.copyRecursively(target)
        target.listFiles { f -> f.name.startsWith("large-") }?.forEach { it.delete() }
    }
}

val copyTestFixtures by tasks.registering(CopyTestFixtures::class) {
    source.set(rootProject.layout.projectDirectory.dir("../features/fixtures/generated"))
    outputDir.set(layout.buildDirectory.dir("generated/testFixtures"))
}

androidComponents {
    onVariants { variant ->
        variant.androidTest
            ?.sources
            ?.assets
            ?.addGeneratedSourceDirectory(copyTestFixtures, CopyTestFixtures::outputDir)
        variant.sources.assets?.addGeneratedSourceDirectory(buildWebReader, BuildWebReader::outputDir)
    }
}

// The web reader (web/reader) is built with npm and packaged as app assets under "web/" (served by ReaderScreen).
abstract class BuildWebReader : DefaultTask() {
    @get:Inject
    abstract val execOperations: ExecOperations

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal
    abstract val webDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun build() {
        val web = webDir.get().asFile
        val install = if (web.resolve("node_modules").isDirectory) "install" else "ci"
        try {
            execOperations.exec {
                workingDir = web
                commandLine("npm", install, "--no-audit", "--no-fund")
            }
            execOperations.exec {
                workingDir = web
                commandLine("npm", "run", "build:all")
            }
        } catch (e: Exception) {
            throw GradleException("Building the web pages needs node and npm on the PATH (see scripts/env.sh): ${e.message}", e)
        }
        // "web" = reader (also used by the in-app WebView), "web-library" = browser library; the server copies both out.
        val out = outputDir.get().asFile
        out.resolve("web").deleteRecursively()
        out.resolve("web-library").deleteRecursively()
        web.resolve("reader/dist").copyRecursively(out.resolve("web"))
        web.resolve("library/dist").copyRecursively(out.resolve("web-library"))
    }
}

val buildWebReader by tasks.registering(BuildWebReader::class) {
    val web = rootProject.layout.projectDirectory.dir("../web")
    webDir.set(web)
    sources.from(
        web.dir("reader/src"),
        web.dir("library/src"),
        web.file("library/index.html"),
        web.file("library/vite.config.ts"),
        web.file("reader/index.html"),
        web.file("reader/package.json"),
        web.file("reader/vite.config.ts"),
        web.dir("reader/vendor"),
        web.file("package.json"),
        web.file("package-lock.json"),
    )
    outputDir.set(layout.buildDirectory.dir("generated/webReader"))
}
