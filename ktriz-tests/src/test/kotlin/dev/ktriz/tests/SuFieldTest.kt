package dev.ktriz.tests

import dev.ktriz.function.Component
import dev.ktriz.function.MAX_MODEL_TEXT_LENGTH
import dev.ktriz.sufield.ActionQuality
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.FieldType.MECHANICAL
import dev.ktriz.sufield.SuField
import dev.ktriz.sufield.SuFieldQuality
import dev.ktriz.sufield.SuFieldQuality.COMPLETE
import dev.ktriz.sufield.SuFieldQuality.INCOMPLETE
import dev.ktriz.sufield.incompleteSuField
import dev.ktriz.sufield.suField
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

class SuFieldTest :
    StringSpec({
        val workpiece = Component("Workpiece")
        val tool = Component("Grinding wheel")

        "SuField.of accepts exactly the consistent ones of all 20 combinations" {
            var accepted = 0
            var rejected = 0
            for (s2 in listOf(null, tool)) {
                for (field in listOf(null, MECHANICAL)) {
                    for (quality in SuFieldQuality.entries) {
                        val complete = s2 != null && field != null
                        val valid = if (quality == INCOMPLETE) !complete else complete
                        if (valid) {
                            val sf = SuField.of(workpiece, s2, field, quality)
                            sf.s1 shouldBe workpiece
                            sf.s2 shouldBe s2
                            sf.field shouldBe field
                            sf.quality shouldBe quality
                            accepted++
                        } else {
                            val message =
                                shouldThrow<IllegalArgumentException> { SuField.of(workpiece, s2, field, quality) }
                                    .message!!
                            message shouldContain if (quality == INCOMPLETE) "INCOMPLETE" else "quality=$quality"
                            if (s2 != null) message shouldContain "s2="
                            rejected++
                        }
                    }
                }
            }
            accepted shouldBe 7
            rejected shouldBe 13
        }

        "a mismatch message quotes the name of s2" {
            val message =
                shouldThrow<IllegalArgumentException> { SuField.of(workpiece, tool, MECHANICAL, INCOMPLETE) }.message!!
            message shouldContain "s2='Grinding wheel'"
        }

        "the DSL functions build the same values as SuField.of" {
            ActionQuality.entries.forEach { action ->
                val sf = suField(s1 = "Workpiece", s2 = "Grinding wheel", field = MECHANICAL, quality = action)
                sf shouldBe SuField.of(workpiece, tool, MECHANICAL, action.quality)
                sf.shouldBeInstanceOf<SuField.Complete>().action shouldBe action
            }
            incompleteSuField(s1 = "Workpiece").shouldBeInstanceOf<SuField.ObjectOnly>() shouldBe
                SuField.of(workpiece, null, null, INCOMPLETE)
            incompleteSuField(
                s1 = "Workpiece",
                s2 = "Grinding wheel",
            ).shouldBeInstanceOf<SuField.WithoutField>() shouldBe
                SuField.of(workpiece, tool, null, INCOMPLETE)
            incompleteSuField(s1 = "Workpiece", field = FieldType.THERMAL)
                .shouldBeInstanceOf<SuField.WithoutSecondSubstance>() shouldBe
                SuField.of(workpiece, null, FieldType.THERMAL, INCOMPLETE)
        }

        "ActionQuality covers every quality except INCOMPLETE" {
            ActionQuality.entries.map { it.quality } shouldBe SuFieldQuality.entries.filter { it != INCOMPLETE }
        }

        "the documented Su-Field example matches the KDoc snippet" {
            val sf =
                suField(
                    s1 = "Workpiece",
                    s2 = "Grinding wheel",
                    field = MECHANICAL,
                    quality = ActionQuality.INSUFFICIENT,
                )

            sf shouldBe SuField.of(workpiece, tool, MECHANICAL, SuFieldQuality.INSUFFICIENT)
        }

        "Su-Field substance names follow the model text rule" {
            for (bad in listOf("", "  ", "a".repeat(MAX_MODEL_TEXT_LENGTH + 1))) {
                shouldThrow<IllegalArgumentException> { incompleteSuField(s1 = bad) }
                shouldThrow<IllegalArgumentException> { incompleteSuField(s1 = "a", s2 = bad) }
                shouldThrow<IllegalArgumentException> {
                    suField(s1 = bad, s2 = "a", field = MECHANICAL, quality = ActionQuality.COMPLETE)
                }
                shouldThrow<IllegalArgumentException> {
                    suField(s1 = "a", s2 = bad, field = MECHANICAL, quality = ActionQuality.COMPLETE)
                }
            }
            val longest = "a".repeat(MAX_MODEL_TEXT_LENGTH)
            suField(s1 = longest, s2 = longest, field = MECHANICAL, quality = ActionQuality.COMPLETE)
                .quality shouldBe COMPLETE
        }
    })
