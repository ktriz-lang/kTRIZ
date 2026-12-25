package dev.ktriz.tests

import dev.ktriz.evolution.EvolutionLaw
import dev.ktriz.evolution.EvolutionLawGroup
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe

class EvolutionLawTest :
    StringSpec({
        "exactly eight entries with gap-free unique ids 1..8" {
            EvolutionLaw.entries.map { it.id } shouldContainExactly (1..8).toList()
        }

        "the name set is pinned against silent extension" {
            EvolutionLaw.entries.map { it.name } shouldContainExactly
                listOf(
                    "COMPLETENESS_OF_PARTS",
                    "ENERGY_CONDUCTIVITY",
                    "HARMONIZATION_OF_RHYTHMS",
                    "INCREASING_IDEALITY",
                    "UNEVEN_DEVELOPMENT_OF_PARTS",
                    "TRANSITION_TO_SUPERSYSTEM",
                    "TRANSITION_TO_MICRO_LEVEL",
                    "INCREASING_SUBSTANCE_FIELD_INVOLVEMENT",
                )
        }

        "grouping is 3/3/2: statics 1-3, kinematics 4-6, dynamics 7-8" {
            fun ids(g: EvolutionLawGroup) = EvolutionLaw.entries.filter { it.group == g }.map { it.id }
            ids(EvolutionLawGroup.STATICS) shouldContainExactly listOf(1, 2, 3)
            ids(EvolutionLawGroup.KINEMATICS) shouldContainExactly listOf(4, 5, 6)
            ids(EvolutionLawGroup.DYNAMICS) shouldContainExactly listOf(7, 8)
        }

        "labels and descriptions are non-blank, distinct and short" {
            EvolutionLaw.entries.forEach {
                it.labelEn.isNotBlank() shouldBe true
                it.description.isNotBlank() shouldBe true
                (it.labelEn == it.description) shouldBe false
                (it.description.length <= 300) shouldBe true
                (it.description.count { c -> c == '.' } <= 2) shouldBe true
            }
        }

        "ofId round-trips and rejects 0 and 9" {
            EvolutionLaw.entries.forEach { EvolutionLaw.ofId(it.id) shouldBe it }
            shouldThrow<IllegalStateException> { EvolutionLaw.ofId(0) }
            shouldThrow<IllegalStateException> { EvolutionLaw.ofId(9) }
        }
    })
