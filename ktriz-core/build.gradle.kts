plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktlint)
}

// JDK 21, nicht 25: kTRIZ wird (wie kUML und kSTEP) als Endnutzer-CLI verteilt.
// Siehe CLAUDE.md, "JDK-Versions-Policy (Entscheidung 2026-07-23)".
kotlin {
    jvmToolchain(21)
}

dependencies {
    // Projektweite Kotlin-Konvention (CLAUDE.md): Logging ausschliesslich ueber kotlin-logging.
    // Nur die Fassade, kein Backend -- ktriz-core ist eine Bibliothek; die lauffaehigen Module
    // (ktriz-cli, ktriz-mcp, ktriz-script) bringen ein SLF4J-Backend selbst mit.
    implementation(libs.kotlin.logging.jvm)
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    testRuntimeOnly(libs.slf4j.simple) // kotlin-logging brings no SLF4J API of its own
}

// Unit tests that need internal declarations live next to them; the cross-module ones are in ktriz-tests.
tasks.withType<Test>().configureEach { useJUnitPlatform() }
