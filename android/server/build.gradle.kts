plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
    application
}

kotlin { jvmToolchain(17) }

application {
    mainClass.set("app.leggio.server.demo.DemoMainKt")
}

dependencies {
    implementation(project(":core"))
    implementation(libs.coroutines.core)
    implementation(libs.serialization.json)
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.websockets)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.serialization.json)
    implementation(libs.ktor.server.partial.content)
    implementation(libs.ktor.server.auto.head)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.junit.platform.suite)
    testImplementation(libs.cucumber.java)
    testImplementation(libs.cucumber.junit.platform)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.ktor.server.test.host)
    testRuntimeOnly(libs.junit.platform.launcher)
}

val repoRoot = rootProject.projectDir.parentFile

// `:server:run --args="--demo"` runs from the repo root so relative paths in the docs work.
tasks.named<JavaExec>("run") {
    workingDir = repoRoot
    standardInput = System.`in`
}

tasks.test {
    useJUnitPlatform()
    // Generated test books (python3 features/fixtures/make_fixtures.py).
    systemProperty("leggio.fixtures", repoRoot.resolve("features/fixtures/generated").absolutePath)
    systemProperty("leggio.webRoot", repoRoot.resolve("web").absolutePath)
    systemProperty("cucumber.features", "../../features")
    systemProperty("cucumber.glue", "app.leggio.server.steps")
    systemProperty("cucumber.filter.tags", "(@T3 or @T4 or @T5) and @server and @approved and not @manual")
    systemProperty("cucumber.plugin", "pretty, summary")
    systemProperty("cucumber.publish.quiet", "true")
    inputs.dir("../../features")
    testLogging { showStandardStreams = true }
}
