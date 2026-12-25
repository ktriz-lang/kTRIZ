package dev.ktriz.tests

import dev.ktriz.cause.CauseChain
import dev.ktriz.cause.causeAnalysis
import dev.ktriz.script.KtrizScriptHost
import dev.ktriz.script.KtrizScriptOutcome
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File

/** The script and the shown output of the shell block in `docs/cause-chains.adoc`. */
private fun documentedExample(): Pair<String, String> {
    val lines = File(System.getProperty("ktriz.repo.root"), "docs/cause-chains.adoc").readLines()
    val cat = lines.indexOf("$ cat leak.ktriz.kts")
    val run = lines.indexOf("$ ktriz run leak.ktriz.kts")
    check(cat >= 0 && run > cat) { "the example of docs/cause-chains.adoc was not found" }
    val end = (run + 1 until lines.size).first { lines[it] == "----" }
    return lines.subList(cat + 1, run).joinToString("\n") to lines.subList(run + 1, end).joinToString("\n")
}

class CauseChainScriptTest :
    StringSpec({
        "the documented script runs without imports and gives exactly the shown report".config(timeout = TIMEOUT) {
            val (script, shown) = documentedExample()
            val outcome = KtrizScriptHost.evalSource(script)
            outcome.shouldBeInstanceOf<KtrizScriptOutcome.Success>()
            outcome.returnValue
                .shouldBeInstanceOf<CauseChain>()
                .causeAnalysis()
                .toText() shouldBe shown
        }
    })
