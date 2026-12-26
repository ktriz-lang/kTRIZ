package dev.ktriz.tests

import dev.ktriz.script.KtrizCheckOutcome
import dev.ktriz.script.KtrizScriptHost
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import java.io.File
import kotlin.script.experimental.annotations.KotlinScript
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.ScriptDiagnostic
import kotlin.script.experimental.host.toScriptSource
import kotlin.script.experimental.jvm.dependenciesFromCurrentContext
import kotlin.script.experimental.jvm.jvm
import kotlin.script.experimental.jvmhost.BasicJvmScriptingHost
import kotlin.script.experimental.jvmhost.createJvmCompilationConfigurationFromTemplate

/** A script without any kTRIZ default import: library examples must list their imports themselves. */
@KotlinScript(fileExtension = "example.kts", compilationConfiguration = PlainExampleConfiguration::class)
abstract class PlainExample

object PlainExampleConfiguration : ScriptCompilationConfiguration({
    jvm { dependenciesFromCurrentContext(wholeClasspath = true) }
})

private const val SKIP_MARKER = "// doc-compile: skip - "
private const val FENCE = "```"

private data class Example(
    val origin: String,
    val code: String,
    val skipped: Boolean = false,
)

private val root = File(System.getProperty("ktriz.repo.root"))

private fun adocFiles(): List<File> =
    listOf(File(root, "README.adoc")) + File(root, "docs").walk().filter { it.extension == "adoc" }

// JVM modules and the source sets of the multiplatform modules.
private val MAIN_SOURCE_DIRS = listOf("src/main/kotlin", "src/commonMain/kotlin", "src/jvmMain/kotlin")

private fun mainSources(): List<File> =
    root
        .listFiles()!!
        .flatMap { module -> MAIN_SOURCE_DIRS.map { File(module, it) } }
        .filter { it.isDirectory }
        .flatMap { dir -> dir.walk().filter { it.extension == "kt" }.toList() }

/** `[source,kotlin...]` blocks delimited by `----`, and ```` ```kotlin ```` fences. */
private fun adocBlocks(file: File): List<Example> {
    val lines = file.readLines()
    val result = mutableListOf<Example>()
    var i = 0
    while (i < lines.size) {
        val source = lines[i].startsWith("[source,kotlin")
        if (source || lines[i].trim() == "${FENCE}kotlin") {
            val open = if (source) i + 1 else i
            val close = if (source) "----" else FENCE
            if (source) check(lines[open] == "----") { "${file.name}:${open + 1}: expected ----" }
            val end = (open + 1 until lines.size).first { lines[it].trim() == close }
            val skipped = i > 0 && lines[i - 1].startsWith(SKIP_MARKER)
            result += Example("${file.name}:${i + 1}", lines.subList(open + 1, end).joinToString("\n"), skipped)
            i = end
        }
        i++
    }
    return result
}

/** The content of `$ cat some.ktriz.kts` in a shell block: up to the next command or the block end. */
private fun catBlocks(file: File): List<Example> {
    val lines = file.readLines()
    return lines.indices
        .filter { lines[it].startsWith("$ cat ") && lines[it].endsWith(".ktriz.kts") }
        .map { start ->
            val end = (start + 1 until lines.size).first { lines[it].startsWith("$ ") || lines[it] == "----" }
            Example("${file.name}:${start + 1}", lines.subList(start + 1, end).joinToString("\n"))
        }
}

private fun kdocBlocks(file: File): List<Example> {
    val lines = file.readLines().map { it.trim().removePrefix("*").removePrefix(" ") }
    return lines.indices
        .filter { lines[it] == "${FENCE}kotlin" }
        .map { start ->
            val end = (start + 1 until lines.size).first { lines[it] == FENCE }
            val indented = file.readLines().subList(start + 1, end)
            val code = indented.joinToString("\n") { it.trimStart().removePrefix("*").removePrefix(" ") }
            Example("${file.name}:${start + 1}", code)
        }
}

private val host = BasicJvmScriptingHost()
private val plainConfiguration = createJvmCompilationConfigurationFromTemplate<PlainExample>()

/** Compiles only, never runs. Returns the error messages. */
private fun errors(example: Example): List<String> =
    if (example.code.lineSequence().any { it.startsWith("import ") }) {
        val result =
            host.runInCoroutineContext {
                host.compiler(example.code.toScriptSource("doc.example.kts"), plainConfiguration)
            }
        val messages = result.reports.filter { it.severity >= ScriptDiagnostic.Severity.ERROR }.map { it.message }
        if (result is ResultWithDiagnostics.Failure && messages.isEmpty()) listOf("compilation failed") else messages
    } else {
        when (val outcome = KtrizScriptHost.checkSource(example.code)) {
            is KtrizCheckOutcome.Ok -> emptyList()
            is KtrizCheckOutcome.CompilationError -> outcome.diagnostics.map { "line ${it.line}: ${it.message}" }
            else -> listOf(outcome.toString())
        }
    }

private val adocExamples = adocFiles().flatMap { adocBlocks(it) }
private val shellExamples = adocFiles().flatMap { catBlocks(it) }
private val kdocExamples = mainSources().flatMap { kdocBlocks(it) }

class DocExamplesCompileTest :
    FunSpec({
        test("every Kotlin block of the documentation is found") {
            val announced =
                adocFiles().sumOf { file ->
                    file.readLines().count { it.startsWith("[source,kotlin") || it.trim() == "${FENCE}kotlin" }
                }
            adocExamples.size shouldBe announced
            val fences = mainSources().sumOf { file -> file.readLines().count { "${FENCE}kotlin" in it } }
            kdocExamples.size shouldBe fences
            adocExamples.size shouldBeGreaterThan 0
            // Pinned: a source directory missing above would silently drop its examples.
            kdocExamples.size shouldBe 9
            shellExamples.size shouldBeGreaterThan 0
        }

        test("exactly one block is skipped, the Gradle build script") {
            adocExamples.count { it.skipped } shouldBe 1
        }

        (adocExamples.filterNot { it.skipped } + shellExamples + kdocExamples).forEach { example ->
            test("compiles: ${example.origin}").config(timeout = TIMEOUT) {
                errors(example).shouldBeEmpty()
            }
        }

        // The control for the test above: a library example that forgets an import must fail.
        test("a library example without its import does not compile").config(timeout = TIMEOUT) {
            val source = "import dev.ktriz.sufield.FieldType\nincompleteSuField(s1 = \"a\")"
            errors(Example("control", source)).size shouldBeGreaterThan 0
        }
    })
