package dev.ktriz.tests

import dev.ktriz.core.InventivePrinciple
import dev.ktriz.mcp.PrincipleResolution
import dev.ktriz.mcp.resolvePrinciple
import dev.ktriz.mcp.suggestPrinciples
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.text.Normalizer

private fun resolved(raw: String) = resolvePrinciple(raw).shouldBeInstanceOf<PrincipleResolution.Resolved>().principle

private fun unknown(raw: String) = resolvePrinciple(raw).shouldBeInstanceOf<PrincipleResolution.Unknown>()

class PrincipleResolutionTest :
    StringSpec({
        "all 40 resolve by id, symbol, English and German label" {
            InventivePrinciple.entries.forEach {
                listOf(it.id.toString(), it.name, it.name.lowercase(), it.labelEn, it.labelDe).forEach { raw ->
                    resolved(raw) shouldBe it
                }
            }
        }

        "labels with slashes and dashes can be typed with a plain hyphen" {
            resolved("Spheroidality - curvature") shouldBe InventivePrinciple.SPHEROIDALITY_CURVATURE
            resolved("kugelähnlichkeit krümmung") shouldBe InventivePrinciple.SPHEROIDALITY_CURVATURE
        }

        "decomposed umlauts resolve" {
            val decomposed = Normalizer.normalize("Örtliche Qualität", Normalizer.Form.NFD)
            resolved(decomposed) shouldBe InventivePrinciple.LOCAL_QUALITY
        }

        "ids outside 1..40 are unknown without suggestions" {
            listOf("0", "41", "-1").forEach { unknown(it).suggestions.shouldBeEmpty() }
        }

        "a typo yields a suggestion" {
            unknown("Segmentaton").suggestions shouldContain InventivePrinciple.SEGMENTATION
            unknown("colour changes").suggestions shouldContain InventivePrinciple.COLOR_CHANGES
            suggestPrinciples("Rückkopplng") shouldContain InventivePrinciple.FEEDBACK
        }

        "blank and over-long values are malformed, long ones get no suggestions" {
            resolvePrinciple("  ").shouldBeInstanceOf<PrincipleResolution.Malformed>()
            resolvePrinciple("x".repeat(513)).shouldBeInstanceOf<PrincipleResolution.Malformed>()
            suggestPrinciples("segmentation ".repeat(6)).shouldBeEmpty()
        }
    })
