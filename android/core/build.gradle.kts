plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(libs.coroutines.core)
    implementation(libs.serialization.json)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.junit.platform.suite)
    testImplementation(libs.cucumber.java)
    testImplementation(libs.cucumber.junit.platform)
    testImplementation(libs.coroutines.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    maxHeapSize = "1g"
    systemProperty("cucumber.features", "../../features")
    systemProperty("cucumber.glue", "app.leggio.core.steps")
    systemProperty("cucumber.filter.tags", "(@T1 or @T2 or @T3 or @T4 or @T5) and @domain and @approved and not @manual")
    systemProperty("cucumber.plugin", "pretty, summary")
    systemProperty("cucumber.publish.quiet", "true")
    inputs.dir("../../features")
    testLogging { showStandardStreams = true }
}
