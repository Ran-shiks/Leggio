plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.ktlint)
}

android {
    namespace = "app.leggio.data"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    sourceSets["androidTest"].assets.srcDir("$projectDir/schemas")
    sourceSets["androidTest"].assets.srcDir(
        layout.buildDirectory
            .dir("fixtureAssets")
            .get()
            .asFile,
    )
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    api(project(":core"))
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.pdfbox.android)
    ksp(libs.room.compiler)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.junit4)
    androidTestImplementation(libs.room.testing)
}

val copyFixtures =
    tasks.register<Copy>("copyFixtures") {
        from(rootProject.layout.projectDirectory.dir("../features/fixtures/generated"))
        into(layout.buildDirectory.dir("fixtureAssets"))
    }

tasks.configureEach {
    if (name.matches(Regex("merge.*AndroidTestAssets"))) dependsOn(copyFixtures)
}
