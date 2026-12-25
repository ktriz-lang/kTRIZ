package dev.ktriz.tests

import dev.ktriz.cli.CliCommand
import dev.ktriz.cli.USAGE_TEXT
import dev.ktriz.cli.checkJson
import dev.ktriz.cli.checkText
import dev.ktriz.cli.exitCodeFor
import dev.ktriz.cli.resolveCommand
import dev.ktriz.script.KtrizCheckOutcome
import dev.ktriz.script.ScriptDiagnosticView
import io.kotest.core.annotation.Isolate
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

private fun CliResult.document(): JsonObject {
    out.trimEnd('\n').lines().size shouldBe 1
    return Json.parseToJsonElement(out).jsonObject
}

@Isolate
class CliCheckTest :
    StringSpec({
        "check parses a path and --output json" {
            resolveCommand(arrayOf("check", "a.ktriz.kts")) shouldBe CliCommand.Check("a.ktriz.kts", false)
            resolveCommand(arrayOf("check", "a.ktriz.kts", "--output", "json")) shouldBe
                CliCommand.Check("a.ktriz.kts", true)
            resolveCommand(arrayOf("check", "--help")).shouldBeInstanceOf<CliCommand.ShowUsage>()
        }

        "check rejects a missing path, a second path and an unknown option" {
            listOf(
                arrayOf("check"),
                arrayOf("check", "a", "b"),
                arrayOf("check", "a", "--nope"),
                arrayOf("check", "a", "--output", "xml"),
            ).forEach { resolveCommand(it).shouldBeInstanceOf<CliCommand.UsageError>() }
        }

        "USAGE_TEXT documents check as compile only" {
            USAGE_TEXT shouldContain "ktriz check"
            USAGE_TEXT shouldContain "Compile only; nothing is executed"
        }

        "a valid script reports that nothing was executed" {
            val script = tempScript("println(\"ran\")\n").path
            val text = cli("check", script)
            text.exitCode shouldBe 0
            text.out.trim() shouldBe "Script compiles; it was not executed."

            val document = cli("check", script, "--output", "json").document()
            document.text("status") shouldBe "success"
            document.getValue("executed").jsonPrimitive.boolean shouldBe false
            document.getValue("diagnostics").jsonArray.size shouldBe 0
        }

        "warnings go to stderr in text mode" {
            val result = cli("check", tempScript("fun f(x: Int) = x as Int\n").path)
            result.exitCode shouldBe 0
            result.err shouldContain "[WARNING] (line 1"
        }

        "check and run report identical diagnostics and suggestions" {
            val script = tempScript("val a = 1\nEngineeringParameter.STRENGHT\n").path
            val checked = cli("check", script, "--output", "json")
            checked.exitCode shouldBe 1
            val check = checked.document()
            val run = cli("run", script, "--output", "json").document()
            check.getValue("diagnostics") shouldBe run.getValue("diagnostics")
            check.text("errorKind") shouldBe "compilation_error"
            check.text("code") shouldBe "KTRIZ-S-001"
            check.getValue("executed").jsonPrimitive.boolean shouldBe false
            check.toString() shouldContain "suggestions"

            val text = cli("check", script)
            text.out shouldBe ""
            text.err shouldContain "Script failed to compile:"
            text.err shouldContain "Did you mean: STRENGTH"
        }

        "a rejected source is reported with its code" {
            val document = cli("check", "/nonexistent/x.ktriz.kts", "--output", "json").document()
            document.text("errorKind") shouldBe "source_rejected"
            document.text("code") shouldBe "KTRIZ-S-012"
        }

        "many and long diagnostics are cut, errors before warnings" {
            val diagnostics =
                List(1_200) { ScriptDiagnosticView("WARNING", "w$it", 1, 1) } +
                    ScriptDiagnosticView("ERROR", "e".repeat(5_000), 2, 1)
            val document = checkJson(KtrizCheckOutcome.CompilationError(diagnostics))
            val kept = document.getValue("diagnostics").jsonArray
            kept.size shouldBe 1_000
            kept.last().jsonObject.text("severity") shouldBe "ERROR"
            kept
                .last()
                .jsonObject
                .text("message")
                .length shouldBe 4_000
            kept
                .first()
                .jsonObject
                .getValue("line")
                .jsonPrimitive.int shouldBe 1
            document.getValue("diagnosticsTruncated").jsonPrimitive.boolean shouldBe true
        }

        "a compiler failure has its own code and exit status 1" {
            val failure = KtrizCheckOutcome.CompilerFailure("java.lang.StackOverflowError")
            exitCodeFor(failure) shouldBe 1
            checkJson(failure).text("errorKind") shouldBe "compiler_failure"
            checkJson(failure).text("code") shouldBe "KTRIZ-S-004"
            checkText(failure) shouldContain "KTRIZ-S-004"
        }
    })
