import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.ktlint)
}

/**
 * Turns the bundled text resources into Kotlin source for the js target, which has no classpath.
 * The files under `src/jvmMain/resources` stay the only source; the output lives under `build/`.
 */
@CacheableTask
abstract class GenerateEmbeddedTexts : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val sources: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun generate() {
        val entries =
            sources.files.sortedBy { it.name }.joinToString("") { file ->
                val chunks = read(file).chunked(CHUNK).joinToString("") { "            \"${escape(it)}\",\n" }
                "        \"${file.name}\" to\n            listOf(\n$chunks            ),\n"
            }
        val target = output.get().asFile
        target.deleteRecursively()
        target.resolve("dev/ktriz/core").mkdirs()
        target.resolve("dev/ktriz/core/EmbeddedTexts.kt").writeText(
            "// Generated from ktriz-core/src/jvmMain/resources. Do not edit.\n" +
                "package dev.ktriz.core\n\n" +
                "internal val EMBEDDED_TEXTS: Map<String, List<String>> =\n" +
                "    mapOf(\n$entries    )\n",
        )
    }

    private fun read(file: File): String {
        check(file.isFile) { "missing bundled text: $file" }
        val text =
            Charsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(file.readBytes()))
                .toString()
        check(!text.startsWith('\uFEFF')) { "byte order mark in $file" }
        check(text.none { it.isSurrogate() }) { "surrogate pair in $file" }
        return text.replace("\r\n", "\n")
    }

    // Pure ASCII output: independent of the platform and the source file encoding.
    private fun escape(chunk: String): String =
        buildString {
            chunk.forEach { c ->
                when {
                    c == '\\' -> append("\\\\")
                    c == '"' -> append("\\\"")
                    c == '$' -> append("\\$")
                    c == '\n' -> append("\\n")
                    c.code in 0x20..0x7E -> append(c)
                    else -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
                }
            }
        }

    private companion object {
        // Far below the 65535-byte limit of a JVM string constant and easy on the js compiler.
        const val CHUNK = 4000
    }
}

val generateEmbeddedTexts =
    tasks.register<GenerateEmbeddedTexts>("generateEmbeddedTexts") {
        val resources = layout.projectDirectory.dir("src/jvmMain/resources/dev/ktriz/core")
        sources.from(
            resources.file("contradiction-matrix-1971.csv"),
            resources.file("inventive-principles-de.txt"),
            resources.file("inventive-principles-en.txt"),
        )
        output.set(layout.buildDirectory.dir("generated/embeddedTexts/jsMain/kotlin"))
    }

// JDK 21, nicht 25: kTRIZ wird (wie kUML und kSTEP) als Endnutzer-CLI verteilt.
// Siehe CLAUDE.md, "JDK-Versions-Policy (Entscheidung 2026-07-23)".
kotlin {
    jvmToolchain(21)
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }

    // Unit tests that need internal declarations live next to them; the cross-module ones are in ktriz-tests.
    jvm {
        testRuns.configureEach { executionTask.configure { useJUnitPlatform() } }
    }
    // No browser(): a klib does not need it, and it would pull Karma, Webpack and Chrome into check.
    js {
        nodejs { testTask { useMocha { timeout = "60s" } } }
    }

    sourceSets {
        jsMain { kotlin.srcDir(generateEmbeddedTexts) }
        commonTest.dependencies { implementation(kotlin("test")) }
        jvmMain.dependencies {
            // Projektweite Kotlin-Konvention (CLAUDE.md): Logging ausschliesslich ueber kotlin-logging.
            // Nur die Fassade, kein Backend -- ktriz-core ist eine Bibliothek; die lauffaehigen Module
            // (ktriz-cli, ktriz-mcp, ktriz-script) bringen ein SLF4J-Backend selbst mit.
            implementation(libs.kotlin.logging.jvm)
        }
        jvmTest.dependencies {
            implementation(libs.kotest.runner.junit5)
            implementation(libs.kotest.assertions.core)
            runtimeOnly(libs.slf4j.simple) // kotlin-logging brings no SLF4J API of its own
        }
    }
}

// ktlint must not judge the generated source.
ktlint {
    filter {
        exclude {
            it.file.path
                .replace('\\', '/')
                .contains("/build/generated/")
        }
    }
}
