plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktlint)
}

kotlin {
    jvmToolchain(21)
    compilerOptions { optIn.add("dev.ktriz.KtrizInternalApi") }
}

dependencies {
    implementation(project(":ktriz-core"))
    implementation(project(":ktriz-json"))
    implementation(project(":ktriz-render-kuml"))
    // Fuer CliMainTest (resolveCommand/USAGE_TEXT) und die ktriz-cli-installDist-Verifikation.
    implementation(project(":ktriz-cli"))
    implementation(project(":ktriz-mcp"))
    // Fuer KtrizScriptHostTest/KtrizScriptHelloWorldTest.
    implementation(project(":ktriz-script"))
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(libs.mcp.kotlin.sdk.server)
    testImplementation(libs.mcp.kotlin.sdk.client)
    testImplementation(libs.mcp.kotlin.sdk.testing) // ChannelTransport
    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.kotlin.scripting.common) // DocExamplesCompileTest
    testImplementation(libs.kotlin.scripting.jvm)
    testImplementation(libs.kotlin.scripting.jvm.host)
    testRuntimeOnly(libs.slf4j.simple) // fuer den Logging-Test
}

// The calibration CSV lives at the repository root (single source); tests run with the module
// directory as working dir, so the absolute path is handed in as a system property.
val calibrationCsv = rootProject.layout.projectDirectory.file("benchmark/calibration-set.csv")

// The documentation examples DocExamplesCompileTest compiles. Declared as an input, otherwise the
// build cache would hand out a stale green result after a documentation change.
val docExamples =
    fileTree(rootProject.layout.projectDirectory) {
        include(
            "README.adoc",
            "docs/**/*.adoc",
            "*/src/main/kotlin/**/*.kt",
            "*/src/commonMain/kotlin/**/*.kt",
            "*/src/jvmMain/kotlin/**/*.kt",
        )
    }

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    inputs.file(calibrationCsv).withPropertyName("calibrationCsv")
    inputs.files(docExamples).withPropertyName("docExamples")
    systemProperty("ktriz.repo.root", rootProject.layout.projectDirectory.asFile.absolutePath)
    systemProperty("ktriz.calibration.csv", calibrationCsv.asFile.absolutePath)
    systemProperty("java.awt.headless", "true")
    systemProperty("ktriz.expected.version", project.version.toString())
}
