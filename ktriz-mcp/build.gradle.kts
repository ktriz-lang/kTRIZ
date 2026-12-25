plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktlint)
    application
}

// JDK 21, not 25: kTRIZ is distributed to end users as a CLI (see CLAUDE.md,
// "JDK-Versions-Policy (Entscheidung 2026-07-23)") -- matches every other module's
// toolchain, no per-module JDK fragmentation.
kotlin {
    jvmToolchain(21)
    compilerOptions { optIn.add("dev.ktriz.KtrizInternalApi") }
}

application {
    mainClass.set("dev.ktriz.mcp.KtrizMcpServerKt")
    // Ueberwiegend Nachschlage-Workload (Enum-Ausgabe + Map-Lookup) plus gelegentliches SVG-Rendering
    // (ELK-Layout): Startup dominiert, Peak-Throughput ist irrelevant -- gleiche Begruendung wie in
    // ktriz-cli. Headless, weil die Render-Tools AWT-Fontmetrik benutzen und ein MCP-Server nie ein
    // Dock-Icon / GUI-Toolkit starten darf.
    applicationDefaultJvmArgs = listOf("-XX:TieredStopAtLevel=1", "-Djava.awt.headless=true")
}

// Gradle 9 Duplikat-Strategie: das MCP-SDK ist Kotlin Multiplatform und kann je nach
// Artefakt-Variante gleichnamige Ressourcen mehrfach in den distTar/distZip-Baum ziehen
// (siehe kUMLs Multi-OS-Pipeline-Tabelle in CLAUDE.md). EXCLUDE statt FAIL, weil ein
// zweiter identischer Ressourcen-Eintrag hier keine echte Mehrdeutigkeit ist.
distributions {
    main {
        contents {
            duplicatesStrategy = DuplicatesStrategy.EXCLUDE
        }
    }
}

// The MCP serverInfo version is read from a filtered resource, so it can never lag behind the
// project version (it said 0.1.0 through v0.3.0 when it was hardcoded). Plain string val outside
// the lambda: no Project capture, safe for the Gradle configuration cache.
val projectVersion = project.version.toString()

tasks.processResources {
    inputs.property("projectVersion", projectVersion)
    filesMatching("ktriz-mcp-version.properties") {
        filter { it.replace("@projectVersion@", projectVersion) }
    }
}

// Not part of runtimeClasspath/runtimeElements, hence absent from the published POM.
val launcherLogging: Configuration by configurations.creating

tasks.startScripts {
    classpath = classpath!! + launcherLogging
}

distributions {
    main {
        contents {
            into("lib") { from(launcherLogging) }
        }
    }
}

dependencies {
    // `api`: these types appear in the public signatures (buildServer(): Server, CallToolResult,
    // JsonObject, EngineeringParameter.toJson()), so consumers of the published POM need them on
    // their compile classpath (scope compile, not runtime).
    api(project(":ktriz-core"))
    // check_script and the shared diagnostics: ktriz-script types appear in public signatures.
    // It brings the embedded Kotlin compiler, so the distribution and the POM grow considerably.
    api(project(":ktriz-script"))
    // The "model" field of the build_* tools.
    implementation(project(":ktriz-json"))
    // Rendering fuer render_su_field_svg / render_function_model_svg. Zieht ELK, EMF, Guava und
    // xtext transitiv mit -- die Distribution von ktriz-mcp wird dadurch deutlich groesser.
    implementation(project(":ktriz-render-kuml"))
    api(libs.mcp.kotlin.sdk.server)
    // Explizit deklariert statt transitiv ueber das MCP-SDK mitgenommen: dieses Modul benutzt
    // JsonObject/buildJsonObject und Job/runBlocking in *eigenem* Quelltext -- eine bewusste,
    // begruendete Abweichung vom kstep-mcp-Muster (das sich auf die Transitivitaet verlaesst).
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.core)
    // Projektweite Kotlin-Konvention (CLAUDE.md): Logging ausschliesslich ueber kotlin-logging.
    implementation(libs.kotlin.logging.jvm)
    // SLF4J backend only for the standalone application distribution (see launcherLogging above),
    // never in the published POM: a library must not force a backend on its consumers.
    launcherLogging(libs.slf4j.simple)

    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(libs.mcp.kotlin.sdk.client)
    testImplementation(libs.mcp.kotlin.sdk.testing) // ChannelTransport
    testRuntimeOnly(libs.slf4j.simple) // for the logging test
}

// Configuration-cache safe: a plain string, no Project capture inside the task configuration.
val expectedVersion = project.version.toString()

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    systemProperty("java.awt.headless", "true")
    systemProperty("ktriz.expected.version", expectedVersion)
}
