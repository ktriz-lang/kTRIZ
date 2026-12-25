package dev.ktriz.render.kuml

import dev.kuml.layout.Point
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlin.math.abs
import kotlin.math.hypot

private fun line(length: Float) = listOf(Point(0f, 0f), Point(length, 0f))

private fun distance(
    a: Point,
    b: Point,
): Float = hypot(a.x - b.x, a.y - b.y)

/**
 * Checks the fitted pattern of a straight line of [length]: it covers exactly `length - head + 2`,
 * has at least two dashes and a dash lies under the base of the arrowhead.
 */
private fun checkDash(length: Float) {
    val head = minOf(ARROW_LENGTH_PX, ARROW_LENGTH_FRACTION * length)
    val stroke = strokeGeometry(line(length), EdgeStrokeStyle.DASHED)
    val (dash, gap) = stroke.dashArray!!.split(" ").map { it.toFloat() }
    val covered = length - head + 2f
    val dashes = Math.round((covered + gap) / (dash + gap))
    dashes shouldBeGreaterThanOrEqualTo 2
    abs(dashes * dash + (dashes - 1) * gap - covered) shouldBeLessThan 0.01f
    abs(dash / gap - 2f) shouldBeLessThan 0.001f
    // The pattern starts with a dash at 0; the head's base must fall into a dash, not a gap.
    ((length - head) % (dash + gap)) shouldBeLessThan dash
}

class StrokeGeometryTest :
    StringSpec({
        "the dash pattern is fitted for every remainder of the length, for a legend sample and a tiny edge" {
            (100..111).forEach { checkDash(it.toFloat()) }
            checkDash(48f)
            checkDash(6f)
        }

        "doubled and wavy heads keep the full width in tight bundles, solid and dashed narrow to 4.5" {
            for (spacing in listOf(0f, 6f, 11f, Float.MAX_VALUE)) {
                arrowHalfWidthPx(EdgeStrokeStyle.DOUBLED, spacing) shouldBe ARROW_HALF_WIDTH_PX
                arrowHalfWidthPx(EdgeStrokeStyle.WAVY, spacing) shouldBe ARROW_HALF_WIDTH_PX
            }
            arrowHalfWidthPx(EdgeStrokeStyle.SOLID, 6f) shouldBe ARROW_MIN_HALF_WIDTH_PX
            arrowHalfWidthPx(EdgeStrokeStyle.DASHED, 12f) shouldBe 12f * ARROW_HALF_WIDTH_SPACING_FACTOR
            arrowHalfWidthPx(EdgeStrokeStyle.DASHED, Float.MAX_VALUE) shouldBe ARROW_HALF_WIDTH_PX
        }

        "a doubled line ends 11px before the tip" {
            val stroke = strokeGeometry(line(100f), EdgeStrokeStyle.DOUBLED)
            stroke.paths shouldHaveSize 2
            stroke.paths.forEach { abs(it.last().x - 89f) shouldBeLessThan 0.01f }
            stroke.arrow.first() shouldBe Point(100f, 0f)
        }

        "a short harmful edge is still wavy and ends straight on the tip" {
            val stroke = strokeGeometry(line(30f), EdgeStrokeStyle.WAVY)
            val path = stroke.paths.single()
            path.maxOf { abs(it.y) } shouldBeGreaterThan 0.5f
            path.last() shouldBe Point(30f, 0f)
            path[path.lastIndex - 1].y shouldBe 0f
            stroke.color shouldBe HARMFUL_COLOR
        }

        "a straight solid or dashed route stays two points" {
            for (style in listOf(EdgeStrokeStyle.SOLID, EdgeStrokeStyle.DASHED)) {
                strokeGeometry(line(90f), style).paths.single() shouldBe line(90f)
            }
        }

        "a curved route gets a straight chord in front of the tip and keeps its ends" {
            val base = (0..20).map { Point(it * 5f, (it * it) / 4f) }
            val path = strokeGeometry(base, EdgeStrokeStyle.SOLID).paths.single()
            path.first() shouldBe base.first()
            path.last() shouldBe base.last()
            val chord = distance(path[path.lastIndex - 1], path.last())
            chord shouldBeLessThan ARROW_LENGTH_PX + 0.01f
            chord shouldBeGreaterThan ARROW_LENGTH_PX - 1f
        }

        "a zero-length edge yields finite geometry and no dash pattern" {
            for (style in EdgeStrokeStyle.entries) {
                val stroke = strokeGeometry(listOf(Point(5f, 5f), Point(5f, 5f)), style)
                (stroke.paths.flatten() + stroke.arrow).forEach {
                    (it.x.isFinite() && it.y.isFinite()) shouldBe true
                }
                stroke.dashArray shouldBe null
            }
        }
    })
