package dev.ktriz.tests

import dev.ktriz.core.EngineeringParameter
import dev.ktriz.mcp.suggestParameters
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import java.text.Normalizer

private fun ids(input: String): List<Int> = suggestParameters(input).map { it.id }

class ParameterSuggestionTest :
    StringSpec({
        "a transposed English symbol suggests STRENGTH first" {
            suggestParameters("STRENGHT").first() shouldBe EngineeringParameter.STRENGTH
        }

        "a transposed German label suggests STRENGTH first" {
            suggestParameters("Festigkiet").first() shouldBe EngineeringParameter.STRENGTH
        }

        "a single German or English word suggests both weight parameters" {
            ids("Gewicht") shouldBe listOf(1, 2)
            ids("weight") shouldBe listOf(1, 2)
        }

        "an ASCII spelling of an umlaut finds the length parameters" {
            ids("Laenge") shouldBe listOf(3, 4)
        }

        "a decomposed (NFD) umlaut is treated like the composed one" {
            ids(Normalizer.normalize("Länge", Normalizer.Form.NFD)) shouldBe listOf(3, 4)
        }

        "a typo in SPEED suggests SPEED" {
            suggestParameters("SPEDD").first() shouldBe EngineeringParameter.SPEED
        }

        "a part of a German compound finds both precision parameters" {
            ids("genauigkeit") shouldBe listOf(28, 29)
        }

        "a matching filler word ranks the stationary parameter first" {
            ids("weight_stationary").first() shouldBe 2
        }

        "noise, numbers, filler words and oversized input suggest nothing" {
            listOf("banana", "foo", "x", "40", "-1", "3.5", "", "Object", "STRUCTURAL_INTEGRITY", "a".repeat(100_000))
                .forEach { suggestParameters(it).shouldBeEmpty() }
        }

        "a word that merely contains a parameter name does not suggest it" {
            suggestParameters("reinforce") shouldNotContain EngineeringParameter.FORCE
        }
    })
