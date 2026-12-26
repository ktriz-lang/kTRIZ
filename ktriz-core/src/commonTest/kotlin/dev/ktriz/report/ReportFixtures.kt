package dev.ktriz.report

import dev.ktriz.analysis.TrizAnalysis
import dev.ktriz.analysis.trizAnalysis
import dev.ktriz.cause.CauseChain
import dev.ktriz.cause.ChainEnd
import dev.ktriz.cause.causeChain
import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.contradiction
import dev.ktriz.function.FunctionModel
import dev.ktriz.function.functionModel
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.physical.physicalContradiction
import dev.ktriz.sufield.ActionQuality
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.StandardSolution
import dev.ktriz.sufield.chainSuField
import dev.ktriz.sufield.doubleSuField
import dev.ktriz.sufield.incompleteSuField
import dev.ktriz.sufield.suField

/** Fixed inputs of the golden reports: umlauts, Markdown syntax and every report section. */
internal fun fixtureModel(): FunctionModel =
    functionModel {
        val pump = component("Pumpe")
        val filter = component("Filter")
        val valve = component("Ventil")
        val bracket = component("Halter <1>")
        val water = component("Wasser")
        useful(from = pump, to = water, verb = "fördert")
        useful(from = valve, to = water, verb = "stoppt")
        insufficient(from = filter, to = water, verb = "reinigt")
        harmful(from = filter, to = water, verb = "bremst")
        excessive(from = pump, to = valve, verb = "drückt")
        useful(from = bracket, to = filter, verb = "hält")
    }

internal fun fixtureChain(): CauseChain =
    causeChain("Seal *leaks*") {
        val worn = rootCause("1. Seal is worn", end = ChainEnd.OPEN)
        val frost = rootCause("Water expands when it freezes", end = ChainEnd.NATURAL_PHENOMENON)
        val limit = rootCause("Budget for a heater", end = ChainEnd.BEYOND_PROJECT_CONTROL)
        val cracked = cause("Seal seat is cracked", because = allOf(frost, limit))
        anyOf(worn, cracked)
    }

internal fun fixtureAnalysis(): TrizAnalysis =
    trizAnalysis(
        title = "Halter [zu schwer]",
        description = "1. Zu schwer.\n# Muss trotzdem stabil bleiben & dicht sein.",
        functionModel = fixtureModel(),
        causeChain = fixtureChain(),
    ) {
        val weight =
            add(
                contradiction(
                    improving = EngineeringParameter.WEIGHT_OF_MOVING_OBJECT,
                    worsening = EngineeringParameter.STRENGTH,
                ),
            )
        add(
            contradiction(
                improving = EngineeringParameter.WEIGHT_OF_MOVING_OBJECT,
                worsening = EngineeringParameter.WEIGHT_OF_STATIONARY_OBJECT,
            ),
        )
        val wall =
            add(
                physicalContradiction(
                    element = "Wand",
                    property = "Dicke",
                    state = "dünn",
                    stateBecause = "Gewicht",
                    oppositeState = "dick",
                    oppositeStateBecause = "Stabilität",
                    separation = SeparationPrinciple.IN_SPACE,
                ),
            )
        add(physicalContradiction(element = "e", property = "p", state = "x", oppositeState = "y"))
        add(suField(s1 = "Teil", s2 = "Werkzeug", field = FieldType.THERMAL, quality = ActionQuality.HARMFUL))
        add(incompleteSuField(s1 = "Teil"))
        add(incompleteSuField(s1 = "Teil", s2 = "Werkzeug"))
        add(incompleteSuField(s1 = "Teil", field = FieldType.MECHANICAL))
        add(
            chainSuField(
                s1 = "Werkstück",
                s2 = "Scheibe",
                s3 = "Spindel",
                field1 = FieldType.MECHANICAL,
                quality1 = ActionQuality.INSUFFICIENT,
                field2 = FieldType.ELECTRIC,
                quality2 = ActionQuality.COMPLETE,
            ),
        )
        add(
            doubleSuField(
                s1 = "Werkstück",
                s2 = "Scheibe",
                field1 = FieldType.MECHANICAL,
                quality1 = ActionQuality.INSUFFICIENT,
                field2 = FieldType.MAGNETIC,
                quality2 = ActionQuality.COMPLETE,
            ),
        )
        idea(title = "Rippen", principle = InventivePrinciple.SEGMENTATION, note = "billig | schnell", answers = weight)
        idea(title = "Zonen", separation = SeparationPrinciple.IN_SPACE, answers = wall)
        idea(title = "Standard", standardSolution = StandardSolution.entries.first())
        idea(title = "- frei", note = "ohne Ursprung")
    }
