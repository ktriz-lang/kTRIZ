package dev.ktriz.tests

import dev.ktriz.function.MAX_MODEL_TEXT_LENGTH
import dev.ktriz.sufield.ActionQuality.HARMFUL
import dev.ktriz.sufield.ActionQuality.INSUFFICIENT
import dev.ktriz.sufield.ExtendedSuField
import dev.ktriz.sufield.FieldType.MECHANICAL
import dev.ktriz.sufield.FieldType.THERMAL
import dev.ktriz.sufield.chainSuField
import dev.ktriz.sufield.doubleSuField
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

private fun chain(
    s1: String = "A",
    s2: String = "B",
    s3: String = "C",
) = chainSuField(
    s1 = s1,
    s2 = s2,
    s3 = s3,
    field1 = MECHANICAL,
    quality1 = INSUFFICIENT,
    field2 = THERMAL,
    quality2 = HARMFUL,
)

private fun double(
    s1: String = "A",
    s2: String = "B",
) = doubleSuField(
    s1 = s1,
    s2 = s2,
    field1 = MECHANICAL,
    quality1 = INSUFFICIENT,
    field2 = THERMAL,
    quality2 = HARMFUL,
)

private fun rows(model: ExtendedSuField) =
    model.actions.map {
        listOf(it.index, it.sourceSymbol, it.source.name, it.targetSymbol, it.target.name, it.field, it.action)
    }

class ExtendedSuFieldTest :
    StringSpec({
        "a chain runs S3 -F2-> S2 -F1-> S1, F1 first" {
            rows(chain()) shouldBe
                listOf(
                    listOf(1, "S2", "B", "S1", "A", MECHANICAL, INSUFFICIENT),
                    listOf(2, "S3", "C", "S2", "B", THERMAL, HARMFUL),
                )
        }

        "both fields of a double model act from S2 on S1" {
            rows(double()) shouldBe
                listOf(
                    listOf(1, "S2", "B", "S1", "A", MECHANICAL, INSUFFICIENT),
                    listOf(2, "S2", "B", "S1", "A", THERMAL, HARMFUL),
                )
        }

        "equal names are allowed and keep their own symbols" {
            val model = chain(s1 = "Same", s3 = "Same")
            model.actions.map { it.sourceSymbol to it.targetSymbol } shouldBe listOf("S2" to "S1", "S3" to "S2")
            model.s1 shouldBe model.s3
        }

        "every substance name follows the model text rule" {
            listOf("", "x".repeat(MAX_MODEL_TEXT_LENGTH + 1)).forEach { bad ->
                shouldThrow<IllegalArgumentException> { chain(s1 = bad) }
                shouldThrow<IllegalArgumentException> { chain(s2 = bad) }
                shouldThrow<IllegalArgumentException> { chain(s3 = bad) }
                shouldThrow<IllegalArgumentException> { double(s1 = bad) }
                shouldThrow<IllegalArgumentException> { double(s2 = bad) }
            }
            chain(s1 = "x".repeat(MAX_MODEL_TEXT_LENGTH)).s1.name.length shouldBe MAX_MODEL_TEXT_LENGTH
        }

        "models compare by value" {
            chain() shouldBe chain()
            double() shouldBe double()
            chain() shouldNotBe chain(s3 = "D")
            double() shouldNotBe double(s2 = "D")
        }
    })
