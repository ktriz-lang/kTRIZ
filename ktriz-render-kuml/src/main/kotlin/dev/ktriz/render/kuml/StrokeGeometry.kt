package dev.ktriz.render.kuml

import dev.kuml.layout.Point
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Everything needed to draw one styled line with its arrowhead -- shared by both renderers and by
 * the legend, so a legend sample can never look different from the line it explains.
 *
 * [paths] holds one polyline, two for [EdgeStrokeStyle.DOUBLED]. [arrow] is tip, left, right.
 */
internal class StrokeGeometry(
    val paths: List<List<Point>>,
    val arrow: List<Point>,
    val color: String,
    val dashArray: String?,
)

private const val DOUBLE_END_OVERLAP_PX = 1f
private const val MIN_SEGMENT_PX = 0.01f
private const val DASH_UNITS = 8f
private const val GAP_UNITS = 4f

private fun segmentLength(
    a: Point,
    b: Point,
): Float {
    val dx = b.x - a.x
    val dy = b.y - a.y
    return sqrt(dx * dx + dy * dy)
}

/** Sum of all segment lengths of this polyline. */
internal fun List<Point>.arcLength(): Float {
    var total = 0f
    for (i in 1 until size) total += segmentLength(this[i - 1], this[i])
    return total
}

/** The part of this polyline up to [lengthPx] of arc length, ending on the interpolated cut point. */
internal fun List<Point>.prefixByLength(lengthPx: Float): List<Point> {
    if (size < 2) return this
    if (lengthPx <= 0f) return listOf(first())
    val out = ArrayList<Point>(size)
    out += first()
    var walked = 0f
    for (i in 1 until size) {
        val a = this[i - 1]
        val b = this[i]
        val seg = segmentLength(a, b)
        if (walked + seg >= lengthPx) {
            val t = if (seg == 0f) 0f else (lengthPx - walked) / seg
            out += Point(x = a.x + (b.x - a.x) * t, y = a.y + (b.y - a.y) * t)
            return out
        }
        walked += seg
        out += b
    }
    return out
}

/**
 * Arrowhead half-width. Doubled and wavy strokes are wide, so their heads keep the full width even
 * in a tight bundle; solid and dashed heads narrow with the anchor spacing.
 */
internal fun arrowHalfWidthPx(
    style: EdgeStrokeStyle,
    anchorSpacingPx: Float,
): Float =
    when (style) {
        EdgeStrokeStyle.DOUBLED, EdgeStrokeStyle.WAVY -> ARROW_HALF_WIDTH_PX
        EdgeStrokeStyle.SOLID, EdgeStrokeStyle.DASHED ->
            (ARROW_HALF_WIDTH_SPACING_FACTOR * anchorSpacingPx)
                .coerceIn(ARROW_MIN_HALF_WIDTH_PX, ARROW_HALF_WIDTH_PX)
    }

/**
 * `stroke-dasharray` fitted to one path: the pattern starts with a full dash at the source and a
 * full dash ends 2px under the arrowhead of length [headPx]. Always at least two dashes, so a short
 * edge never reads as solid.
 */
internal fun dashArrayFor(
    pathLengthPx: Float,
    headPx: Float,
): String {
    val covered = pathLengthPx - headPx + 2f
    val dashes = max(2, ((covered + GAP_UNITS) / (DASH_UNITS + GAP_UNITS)).roundToInt())
    val unit = covered / ((DASH_UNITS + GAP_UNITS) * dashes - GAP_UNITS)
    return "${DASH_UNITS * unit} ${GAP_UNITS * unit}"
}

/**
 * Turns a base polyline into the drawn geometry of [style]. The last part in front of the tip is
 * replaced by a straight chord and the arrowhead follows that chord; a base whose last segment
 * already covers it stays untouched. Label placement keeps working on the unmodified base.
 */
internal fun strokeGeometry(
    base: List<Point>,
    style: EdgeStrokeStyle,
    anchorSpacingPx: Float = Float.MAX_VALUE,
): StrokeGeometry {
    val color = if (style == EdgeStrokeStyle.WAVY) HARMFUL_COLOR else EDGE_STROKE_COLOR
    val tip = base.last()
    val length = base.arcLength()
    if (length <= 0f) return StrokeGeometry(listOf(base), listOf(tip, tip, tip), color, null)

    val head = minOf(ARROW_LENGTH_PX, ARROW_LENGTH_FRACTION * length)
    val straight =
        if (style == EdgeStrokeStyle.WAVY) {
            minOf(WAVY_STRAIGHT_END_PX, WAVY_STRAIGHT_END_FRACTION * length)
        } else {
            head
        }
    val prefix = base.prefixByLength(length - straight)
    val arrow = arrowheadPoints(listOf(prefix.last(), tip), head, arrowHalfWidthPx(style, anchorSpacingPx))
    // True if the cut point lies in the base's last segment: nothing to straighten then.
    val straightened = if (prefix.size >= base.size) base else prefix + tip

    val paths: List<List<Point>> =
        when (style) {
            EdgeStrokeStyle.SOLID, EdgeStrokeStyle.DASHED -> listOf(straightened)
            EdgeStrokeStyle.DOUBLED -> {
                // Both strokes stop inside the arrowhead instead of poking out beside its tip.
                val shortened =
                    straightened.withoutShortEnd(
                        straightened.arcLength() - (head - DOUBLE_END_OVERLAP_PX).coerceAtLeast(0f),
                    )
                listOf(
                    shortened.offsetPerpendicular(DOUBLE_STROKE_GAP_PX / 2f),
                    shortened.offsetPerpendicular(-DOUBLE_STROKE_GAP_PX / 2f),
                )
            }
            EdgeStrokeStyle.WAVY -> {
                val amplitude = groupWaveAmplitudePx(anchorSpacingPx)
                listOf(wavyPathPoints(prefix, amplitudePx = amplitude, taperPx = WAVE_TAPER_PX) + tip)
            }
        }
    val dashArray =
        if (style == EdgeStrokeStyle.DASHED) dashArrayFor(straightened.arcLength(), head) else null
    return StrokeGeometry(paths, arrow, color, dashArray)
}

/** [prefixByLength] without a near-zero last segment, whose direction would only be rounding noise. */
private fun List<Point>.withoutShortEnd(lengthPx: Float): List<Point> {
    val cut = prefixByLength(lengthPx)
    if (cut.size < 3 || segmentLength(cut[cut.lastIndex - 1], cut.last()) >= MIN_SEGMENT_PX) return cut
    return cut.subList(0, cut.lastIndex - 1) + cut.last()
}
