package dev.ktriz.tests

import dev.ktriz.function.TrimmingAnalysis
import dev.ktriz.script.KtrizScriptHost
import dev.ktriz.script.KtrizScriptOutcome
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File

/** The script and the shown output of the shell block in `docs/trimming.adoc`. */
private fun documentedExample(): Pair<String, String> {
    val lines = File(System.getProperty("ktriz.repo.root"), "docs/trimming.adoc").readLines()
    val cat = lines.indexOf("$ cat purifier.ktriz.kts")
    val run = lines.indexOf("$ ktriz run purifier.ktriz.kts")
    check(cat >= 0 && run > cat) { "the example of docs/trimming.adoc was not found" }
    val end = (run + 1 until lines.size).first { lines[it] == "----" }
    return lines.subList(cat + 1, run).joinToString("\n") to lines.subList(run + 1, end).joinToString("\n")
}

class TrimmingScriptTest :
    StringSpec({
        "the documented script runs without imports and gives exactly the shown report".config(timeout = TIMEOUT) {
            val (script, shown) = documentedExample()
            val outcome = KtrizScriptHost.evalSource(script)
            outcome.shouldBeInstanceOf<KtrizScriptOutcome.Success>()
            outcome.returnValue.shouldBeInstanceOf<TrimmingAnalysis>().toText() shouldBe shown
        }

        "a script without imports gets the German report".config(timeout = TIMEOUT) {
            val outcome =
                KtrizScriptHost.evalSource(
                    """
                    val fm = functionModel { useful(component("Pumpe"), component("Wasser"), "bewegt") }
                    fm.trimmingAnalysis(keep = setOf("Wasser")).toText(TextLanguage.DE)
                    """.trimIndent(),
                )
            outcome.shouldBeInstanceOf<KtrizScriptOutcome.Success>()
            outcome.returnValue.shouldBeInstanceOf<String>() shouldStartWith "Trimming-Analyse:"
        }
    })
