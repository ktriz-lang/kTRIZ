package dev.ktriz.render.kuml

import dev.ktriz.function.FunctionModel
import dev.ktriz.function.functionModel
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.comparables.shouldBeLessThanOrEqualTo
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe

// Sample models and the before/after comparison for LabelRepairTest. No assertion says that
// something has to move: the ELK layouts depend on the platform's fonts.

private val VERBS =
    listOf(
        "überträgt Schwingungsenergie auf",
        "verunreinigt",
        "kühlt",
        "beschädigt die Oberfläche von",
        "schmiert",
        "erwärmt ungleichmäßig",
        "trägt",
        "misst",
        "dämpft unzureichend",
        "verschleißt",
    )

private fun hub(n: Int): FunctionModel =
    functionModel {
        val h = component("Hauptgetriebe")
        val cs = (0 until n).map { component("Bauteil $it") }
        cs.forEachIndexed { i, c ->
            val v = VERBS[i % VERBS.size]
            when (i % 4) {
                0 -> useful(h, c, v)
                1 -> harmful(c, h, v)
                2 -> insufficient(h, c, v)
                else -> excessive(c, h, v)
            }
        }
        useful(cs[0], cs[1], "führt")
        harmful(cs[2], cs[3], "verunreinigt")
        harmful(h, h, "erhitzt sich selbst")
        useful(h, h, "stützt")
        useful(h, cs[0], "überträgt Drehmoment auf")
        insufficient(h, cs[0], "schmiert")
    }

private fun chain(): FunctionModel =
    functionModel {
        val c = (0 until 12).map { component("Station $it") }
        for (i in 0 until 11) useful(c[i], c[i + 1], VERBS[i % VERBS.size])
        harmful(c[5], c[1], "verunreinigt")
        harmful(c[11], c[0], "überträgt Schwingungsenergie auf")
        insufficient(c[8], c[3], "kühlt")
        harmful(c[4], c[4], "überhitzt")
        harmful(c[7], c[7], "verschleißt")
        useful(c[2], c[6], "trägt")
    }

private fun mesh(): FunctionModel =
    functionModel {
        val c = (0 until 10).map { component("Modul $it") }
        for (i in 0 until 22) {
            val a = c[i % 10]
            val b = c[(i * 3 + 1 + i / 10) % 10]
            val v = VERBS[(i * 7) % VERBS.size]
            when (i % 4) {
                0 -> useful(a, b, v)
                1 -> harmful(a, b, v)
                2 -> insufficient(a, b, v)
                else -> excessive(a, b, v)
            }
        }
    }

private fun sparse(): FunctionModel =
    functionModel {
        val a = component("Motor")
        val b = component("Kühlmittel")
        val c = component("Pumpe")
        useful(b, a, "kühlt")
        useful(c, b, "fördert")
        harmful(a, a, "verschleißt")
    }

private fun bundle(n: Int): FunctionModel =
    functionModel {
        val a = component("Alpha")
        val b = component("Beta")
        repeat(n) { i ->
            val forward = i % 3 != 2
            val from = if (forward) a else b
            val to = if (forward) b else a
            when (i % 4) {
                0 -> useful(from, to, "act$i")
                1 -> insufficient(from, to, "act$i")
                2 -> excessive(from, to, "act$i")
                else -> harmful(from, to, "act$i")
            }
        }
    }

internal fun sampleModels(): List<Pair<String, FunctionModel>> =
    listOf(
        "hub12" to hub(12),
        "chain" to chain(),
        "mesh" to mesh(),
        "b6" to bundle(6),
        "b12" to bundle(12),
        "b24" to bundle(24),
        "sparse" to sparse(),
    )

private fun EdgeLabelPlacement.box() = edgeLabelBoxAt(text, centerX, baselineY)

private class Totals(
    val labelLabel: Int,
    val labelNode: Int,
    val truncated: Int,
    val labelForeign: Int,
)

private fun totals(
    plan: RenderPlan,
    inspector: LabelInspector,
): Totals {
    val boxes = plan.labels.values.map { it.box() }
    val labelLabel =
        boxes.indices.sumOf { i ->
            (i + 1 until boxes.size).count {
                boxes[i].overlapAreaWith(boxes[it]) >
                    0f
            }
        }
    val nodes =
        plan.result.nodes.values
            .map { it.bounds.toLabelBox() }
    val labelNode = boxes.sumOf { box -> nodes.count { box.overlapAreaWith(it) > 0f } }
    val foreign = plan.labels.entries.sumOf { inspector.score(it.key, it.value.box()).crossed }
    return Totals(labelLabel, labelNode, plan.labels.values.count { it.truncated }, foreign)
}

/** Distance from the label box of edge [index] to the nearest foreign route. */
private fun RenderPlan.foreignDistance(
    index: Int,
    box: LabelBox,
): Float =
    geometry.bases
        .filterKeys { it != index }
        .values
        .minOfOrNull { boxDistance(box, it) } ?: Float.MAX_VALUE

/** Compares the placement without and with the repair pass for [fm] and checks every moved label. */
internal fun measureRepair(
    name: String,
    fm: FunctionModel,
) {
    val before = fm.computeRenderPlan(repair = false)
    val after = fm.computeRenderPlan()
    val inspector = LabelInspector(fm.edges, before.geometry, fm.lineObstacles(before.geometry))
    var moved = 0
    var maxBefore = 0f
    var maxAfter = 0f
    for ((index, old) in before.labels) {
        val new = after.labels.getValue(index)
        val oldScore = inspector.score(index, old.box())
        val newScore = inspector.score(index, new.box())
        maxBefore = maxOf(maxBefore, oldScore.ownDistancePx)
        maxAfter = maxOf(maxAfter, newScore.ownDistancePx)
        if (new == old) continue
        moved++
        (newScore.struck && !oldScore.struck) shouldBe false
        newScore.crossed shouldBeLessThanOrEqual oldScore.crossed
        newScore.arrows shouldBeLessThanOrEqual oldScore.arrows
        newScore.competing shouldBe false
        newScore.ownDistancePx shouldBeLessThanOrEqualTo maxOf(oldScore.ownDistancePx, 12f)
        for (flatOnly in listOf(false, true)) {
            inspector.ownLineLength(index, new.box(), flatOnly) shouldBeLessThanOrEqualTo
                inspector.ownLineLength(index, old.box(), flatOnly) + 0.5f
        }
        println(
            "REPAIR $name e$index '${new.text}' crossed ${oldScore.crossed}->${newScore.crossed} " +
                "own %.1f->%.1f".format(oldScore.ownDistancePx, newScore.ownDistancePx),
        )
        if (newScore.ownDistancePx > oldScore.ownDistancePx + 1f) {
            println("REPAIR-FARTHER $name e$index '${new.text}'")
        }
        val closerBefore = before.foreignDistance(index, old.box()) < oldScore.ownDistancePx - 0.5f
        val closerAfter = after.foreignDistance(index, new.box()) < newScore.ownDistancePx - 0.5f
        if (closerAfter && !closerBefore) println("REPAIR-CLOSER-TO-FOREIGN $name e$index '${new.text}'")
    }
    val old = totals(before, inspector)
    val new = totals(after, inspector)
    println(
        "REPAIR-TOTAL $name moved=$moved crossings ${old.labelForeign}->${new.labelForeign} " +
            "overlaps ${old.labelLabel}/${old.labelNode}->${new.labelLabel}/${new.labelNode} " +
            "truncated ${old.truncated}->${new.truncated} maxOwn %.1f->%.1f".format(maxBefore, maxAfter),
    )
    new.labelForeign shouldBeLessThanOrEqual old.labelForeign
    new.labelLabel shouldBeLessThanOrEqual old.labelLabel
    new.labelNode shouldBeLessThanOrEqual old.labelNode
    new.truncated shouldBeLessThanOrEqual old.truncated
    if (name == "sparse") after.labels shouldBe before.labels
    labelsBelowContentShouldBeEmpty(fm.renderSvg())
}

/** No verb label baseline reaches down to the legend (both live in the same coordinate group). */
private fun labelsBelowContentShouldBeEmpty(svg: String) {
    val legend = svg.substringAfter("""<g class="ktriz-legend">""").substringBefore("</g>")
    val legendTop =
        Regex("""points="([^"]*)"""")
            .findAll(legend)
            .flatMap { m -> m.groupValues[1].split(" ").map { it.substringAfter(",").toFloat() } }
            .min()
    val verbs =
        Regex("""<text class="ktriz-verb" x="[^"]*" y="([^"]*)"""")
            .findAll(svg)
            .map { it.groupValues[1].toFloat() }
            .toList()
    verbs.size shouldBeGreaterThan 0
    verbs.filter { it >= legendTop }.shouldBeEmpty()
}
