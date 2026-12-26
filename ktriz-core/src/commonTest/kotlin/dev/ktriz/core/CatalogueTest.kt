package dev.ktriz.core

import dev.ktriz.evolution.EvolutionLaw
import dev.ktriz.evolution.EvolutionLawGroup
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.StandardSolution
import dev.ktriz.sufield.StandardSolutionClass
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The catalogues are complete and the bundled texts load on every platform. */
class CatalogueTest {
    @Test
    fun parameters() {
        assertEquals((1..39).toList(), EngineeringParameter.entries.map { it.id })
        assertEquals("Festigkeit", EngineeringParameter.STRENGTH.labelDe)
    }

    @Test
    fun principlesWithTexts() {
        assertEquals((1..40).toList(), InventivePrinciple.entries.map { it.id })
        for (language in TextLanguage.entries) {
            for (principle in InventivePrinciple.entries) {
                val text = principle.text(language)
                assertTrue(text.summary.isNotBlank() && text.actions.isNotEmpty() && text.examples.isNotEmpty())
            }
        }
        assertEquals(
            "Das Objekt in unabhängige Teile gliedern, die sich einzeln handhaben lassen.",
            InventivePrinciple.SEGMENTATION.text(TextLanguage.DE).summary,
        )
        val german = InventivePrinciple.entries.joinToString { it.text(TextLanguage.DE).summary }
        for (umlaut in listOf("ä", "ö", "ü")) assertContains(german, umlaut)
    }

    @Test
    fun otherCatalogues() {
        assertEquals(4, SeparationPrinciple.entries.size)
        assertEquals(76, StandardSolution.entries.size)
        assertEquals(listOf(13, 23, 6, 17, 17), StandardSolutionClass.entries.map { it.solutionCount })
        for (solutionClass in StandardSolutionClass.entries) {
            assertEquals(
                solutionClass.solutionCount,
                StandardSolution.entries.count { it.standardClass == solutionClass },
            )
        }
        assertEquals((1..6).toList(), FieldType.entries.map { it.id })
        assertEquals((1..EvolutionLaw.entries.size).toList(), EvolutionLaw.entries.map { it.id })
        assertEquals(EvolutionLawGroup.entries.toSet(), EvolutionLaw.entries.map { it.group }.toSet())
    }
}
