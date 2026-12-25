package dev.ktriz.tests

import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.TextLanguage
import dev.ktriz.core.text
import dev.ktriz.script.KtrizScriptHost
import dev.ktriz.script.KtrizScriptOutcome
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

class InventivePrincipleScriptTest :
    StringSpec({
        "a script can read a description" {
            val outcome = KtrizScriptHost.evalSource("InventivePrinciple.SEGMENTATION.text(TextLanguage.DE).summary")
            (outcome as KtrizScriptOutcome.Success).returnValue shouldBe
                InventivePrinciple.SEGMENTATION.text(TextLanguage.DE).summary
        }
    })
