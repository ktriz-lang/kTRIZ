package dev.ktriz.render.kuml

import dev.ktriz.function.FunctionModel
import dev.ktriz.function.functionModel
import dev.kuml.layout.Point
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.comparables.shouldBeLessThanOrEqualTo
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.math.max

// Only relations inside one process: text widths come from the platform's fonts.

private const val X = 2100f
private const val Y = 1000f

/** Verb of the label under test; long enough that a place 6 px off the crossing line is still crossed. */
private const val SUBJECT = "interacts"

private fun hline(
    y: Float,
    from: Float,
    to: Float,
) = listOf(Point(from, y), Point(to, y))

/** A vertical line through x, long downwards so that its own label sits far from the subject. */
private fun vline(x: Float) = listOf(Point(x, Y - 60f), Point(x, Y + 600f))

/** The own edge is wavy when [wavy], every further edge is a plain useful one. */
private fun model(
    edgeCount: Int,
    wavy: Boolean = false,
): FunctionModel =
    functionModel {
        val a = component("Alpha")
        val b = component("Beta")
        if (wavy) harmful(a, b, SUBJECT) else useful(a, b, SUBJECT)
        repeat(edgeCount - 1) { useful(a, b, "other$it") }
    }

private class Repaired(
    val subject: EdgeLabelPlacement,
    val start: EdgeLabelPlacement,
    val inspector: LabelInspector,
) {
    val box = edgeLabelBoxAt(subject.text, subject.centerX, subject.baselineY)
}

/**
 * Repairs edge 0, whose label starts at the greedy candidate 0 above the midpoint; all other labels
 * are parked far away, so only the geometry decides.
 */
private fun FunctionModel.repairSubject(
    segments: List<List<Point>>,
    truncated: Boolean = false,
): Repaired {
    val geometry = EdgeGeometry(bases = segments.withIndex().associate { it.index to it.value })
    val obstacles = lineObstacles(geometry)
    val mid = midpointOf(segments[0])
    val start = EdgeLabelPlacement(SUBJECT, truncated, mid.x, mid.y - EDGE_LABEL_BASE_OFFSET_PX)
    val placements =
        segments.indices.associateWith {
            if (it == 0) start else EdgeLabelPlacement(edges[it].verb, false, X + 1000f + 100f * it, Y - 500f)
        }
    val out = repairLabels(computeRenderPlan().result, geometry, obstacles, placements)
    out.keys.toList() shouldBe placements.keys.toList()
    return Repaired(out.getValue(0), start, LabelInspector(edges, geometry, obstacles))
}

private val OWN = hline(Y, X - 100f, X + 100f)

/** A crossed label: the starting point from which a candidate has to improve. */
private val CROSSED =
    LabelScore(struck = false, crossed = 2, competing = false, arrows = 0, foreignLengthPx = 20f, ownDistancePx = 4f)

/** Fewer crossings than [CROSSED] and otherwise no worse. */
private val BETTER = CROSSED.copy(crossed = 1, foreignLengthPx = 10f)

class LabelRepairTest :
    StringSpec({
        "a side place beyond a parallel foreign line does not win" {
            val without = model(2, wavy = true).repairSubject(listOf(OWN, vline(X)))
            without.subject.baselineY shouldBeLessThan Y

            val parallel = hline(Y - 4f, X - 100f, X + 900f)
            val with = model(3, wavy = true).repairSubject(listOf(OWN, vline(X), parallel))
            with.inspector.score(0, without.box).crossed shouldBe 0
            with.inspector.score(0, without.box).competing shouldBe true
            with.subject shouldNotBe with.start
            with.box.minY shouldBeGreaterThan Y
        }

        "a place with a foreign line between label and own edge does not win" {
            val without = model(2, wavy = true).repairSubject(listOf(OWN, vline(X)))
            without.subject.centerX shouldBeLessThan X
            without.subject.baselineY shouldBeLessThan Y

            // A short slanted stroke under the place chosen above: it does not cross that box, but
            // runs between it and the own edge.
            val x = without.subject.centerX
            val between = listOf(Point(x + 0.5f, Y - 3.5f), Point(x - 1f, Y - 0.5f))
            val with = model(3, wavy = true).repairSubject(listOf(OWN, vline(X), between))
            with.inspector.score(0, without.box).crossed shouldBe 0
            with.inspector.score(0, without.box).competing shouldBe true
            with.subject shouldNotBe without.subject
            with.subject shouldNotBe with.start
            with.inspector.score(0, with.box).competing shouldBe false
        }

        "a label without a crossing foreign line stays exactly where it is" {
            val r = model(2).repairSubject(listOf(OWN, hline(Y + 300f, X - 100f, X + 100f)))
            r.subject shouldBe r.start
        }

        "a side place on a vertical segment that covers the horizontal one does not win" {
            val own = listOf(Point(X + 30f, Y), Point(X, Y), Point(X, Y + 30f))
            val r = model(2).repairSubject(listOf(own, vline(X - 2f)))
            // The place right of the vertical segment 3 px below the corner: free of foreign
            // lines, but it covers the horizontal part of the own route.
            val box0 = edgeLabelBoxAt(SUBJECT, 0f, 0f)
            val width = box0.maxX - box0.minX
            val forbiddenX = X + width / 2f + STROKE_WIDTH_PX / 2f + 3f
            val forbiddenBaseline = Y + 3f - (box0.minY + box0.maxY) / 2f
            val forbidden = edgeLabelBoxAt(SUBJECT, forbiddenX, forbiddenBaseline)
            r.inspector.score(0, forbidden).crossed shouldBe 0
            r.inspector.score(0, forbidden).competing shouldBe false
            r.inspector.ownLineLength(0, forbidden, flatOnly = false) shouldBeGreaterThan 0.5f

            r.subject shouldNotBe r.start
            r.inspector.ownLineLength(0, r.box, flatOnly = false) shouldBeLessThanOrEqualTo 0.5f
        }

        "a label crossed at all levels 0..3 moves to a free side place" {
            val segments = listOf(OWN, vline(X))
            val r = model(2).repairSubject(segments)
            val step = max(EDGE_LABEL_STACK_STEP_PX, r.box.maxY - r.box.minY + 2f * LABEL_COLLISION_PAD_PX)
            for (c in 0..LABEL_LINE_SEARCH_MAX_CANDIDATE) {
                val sign = if (c % 2 == 1) -1f else 1f
                val y = Y - EDGE_LABEL_BASE_OFFSET_PX + sign * ((c + 1) / 2) * step
                r.inspector.score(0, edgeLabelBoxAt(SUBJECT, X, y)).crossed shouldBe 1
            }
            r.subject.centerX shouldNotBe X
            r.inspector.score(0, r.box).crossed shouldBe 0
            r.inspector.score(0, r.box).competing shouldBe false
        }

        "a truncated label is not moved even though a foreign line crosses it" {
            val segments = listOf(OWN, vline(X))
            model(2).repairSubject(segments).let { it.subject shouldNotBe it.start }
            val r = model(2).repairSubject(segments, truncated = true)
            r.inspector.score(0, r.box).crossed shouldBe 1
            r.subject shouldBe r.start
        }

        "a candidate that is newly struck through is rejected" {
            acceptable(BETTER, CROSSED) shouldBe true
            acceptable(BETTER.copy(struck = true), CROSSED) shouldBe false
            acceptable(BETTER.copy(struck = true), CROSSED.copy(struck = true)) shouldBe true
        }

        "a candidate that covers more arrowheads is rejected" {
            acceptable(BETTER.copy(arrows = 1), CROSSED) shouldBe false
            acceptable(BETTER.copy(arrows = 1), CROSSED.copy(arrows = 1)) shouldBe true
        }

        "a candidate may not move farther than 12 px from its route, unless the label was farther" {
            acceptable(BETTER.copy(ownDistancePx = 12f), CROSSED) shouldBe true
            acceptable(BETTER.copy(ownDistancePx = 12.5f), CROSSED) shouldBe false
            val far = CROSSED.copy(ownDistancePx = 20f)
            acceptable(BETTER.copy(ownDistancePx = 20f), far) shouldBe true
            acceptable(BETTER.copy(ownDistancePx = 20.5f), far) shouldBe false
        }

        "a level place may not cover more flat own line than the old place" {
            // Less of the own line in total than before, but a flat piece where there was none.
            ownLineAllowed(total = 8f, flat = 8f, totalBefore = 14f, flatBefore = 0f, beside = false) shouldBe false
            ownLineAllowed(total = 8f, flat = 0f, totalBefore = 14f, flatBefore = 0f, beside = false) shouldBe true
            ownLineAllowed(total = 8f, flat = 8f, totalBefore = 14f, flatBefore = 8f, beside = false) shouldBe true
            ownLineAllowed(total = 15f, flat = 0f, totalBefore = 14f, flatBefore = 0f, beside = false) shouldBe false
            ownLineAllowed(total = 8f, flat = 0f, totalBefore = 14f, flatBefore = 0f, beside = true) shouldBe false
        }

        "only near-horizontal parts of the own line count as flat" {
            val own = listOf(Point(X, Y), Point(X + 10f, Y), Point(X + 20f, Y + 10f))
            val inspector = model(1).repairSubject(listOf(own)).inspector
            val box = LabelBox(X - 5f, Y - 5f, X + 30f, Y + 15f)
            val flat = inspector.ownLineLength(0, box, flatOnly = true)
            flat shouldBeGreaterThan 5f
            inspector.ownLineLength(0, box, flatOnly = false) shouldBeGreaterThan flat + 5f
        }

        "a candidate that only shortens the foreign line length is rejected" {
            acceptable(CROSSED.copy(foreignLengthPx = 5f), CROSSED) shouldBe false
        }

        "the own-line rule measures flat parts of the candidate and of the old place" {
            // A steep leg followed by a flat one; hand-made boxes, so no font is involved.
            val own = listOf(Point(X, Y), Point(X + 20f, Y + 60f), Point(X + 200f, Y + 60f))
            val inspector = model(1).repairSubject(listOf(own)).inspector
            val steep = LabelBox(X - 5f, Y + 5f, X + 25f, Y + 45f)
            val flat = LabelBox(X + 100f, Y + 55f, X + 110f, Y + 65f)
            val nextFlat = LabelBox(X + 130f, Y + 55f, X + 140f, Y + 65f)

            // Less of the own line than the old place, but a flat piece where there was none.
            inspector.ownLineAllowed(0, flat, current = steep, beside = false) shouldBe false
            // As much flat line as before is fine.
            inspector.ownLineAllowed(0, nextFlat, current = flat, beside = false) shouldBe true
        }

        "a flat foreign line through most of the text strikes the label through" {
            val box = LabelBox(X - 20f, Y + 93f, X + 20f, Y + 107f)

            fun struck(foreign: List<Point>) =
                model(2)
                    .repairSubject(listOf(OWN, foreign))
                    .inspector
                    .score(0, box)
                    .struck

            struck(hline(Y + 100f, X - 100f, X + 100f)) shouldBe true
            struck(hline(Y + 100f, X + 10f, X + 100f)) shouldBe false
            struck(vline(X)) shouldBe false
        }

        "a label box over the tip of a line counts its arrowhead" {
            val foreign = hline(Y + 100f, X - 100f, X + 100f)
            val inspector = model(2).repairSubject(listOf(OWN, foreign)).inspector

            inspector.score(0, LabelBox(X + 90f, Y + 93f, X + 110f, Y + 107f)).arrows shouldBe 1
            inspector.score(0, LabelBox(X - 20f, Y + 93f, X + 20f, Y + 107f)).arrows shouldBe 0
        }

        "boxDistance is zero inside, measures the gap outside and skips non-finite segments" {
            val box = LabelBox(0f, 0f, 10f, 10f)
            boxDistance(box, listOf(Point(-5f, 5f), Point(15f, 5f))) shouldBe 0f
            boxDistance(box, listOf(Point(0f, 13f), Point(10f, 13f))) shouldBe 3f
            boxDistance(box, listOf(Point(20f, 5f), Point(20f, 5f))) shouldBe 10f
            boxDistance(box, listOf(Point(Float.NaN, 0f), Point(1f, 1f))) shouldBe Float.MAX_VALUE
        }

        "measurement: the repair only improves the moved labels of the sample models" {
            for ((name, fm) in sampleModels()) {
                measureRepair(name, fm)
            }
        }
    })
