package dev.ktriz.render.kuml

import dev.ktriz.function.FunctionEdge
import dev.ktriz.function.FunctionModel
import dev.kuml.layout.LayoutResult
import dev.kuml.layout.Point
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Route positions (fraction of the arc length) a label may be placed beside, nearest the midpoint first. */
private val SIDE_POSITIONS =
    floatArrayOf(0.5f, 0.45f, 0.55f, 0.4f, 0.6f, 0.35f, 0.65f, 0.3f, 0.7f, 0.25f, 0.75f, 0.2f, 0.8f)

/** Positions other than the midpoint keep at least this arc length to both ends of the route. */
private const val MIN_END_DISTANCE_PX = 20f

/** Gap between a side candidate and its edge, on top of the edge's own stroke half-width. */
private const val SIDE_GAP_PX = 3f

/** A moved label may be at most this far from its own route (or as far as it already was, if farther). */
private const val MAX_OWN_DISTANCE_PX = 12f

/** Two segments count as parallel above this absolute cosine of their angle. */
private const val PARALLEL_COS = 0.9f

/** A parallel foreign segment competes if it is closer to the label than the own route plus this margin. */
private const val COMPETE_MARGIN_PX = 3f

/** A segment counts as flat when `|dy| <= FLAT_SLOPE * |dx|`. */
private const val FLAT_SLOPE = 0.36f

/** A label is struck through when one flat foreign line covers more than this share of the text width. */
private const val STRUCK_FRACTION = 0.5f

/** Extra own-line length (px) a moved label may cover before it counts as covering more of its own line. */
private const val OWN_LINE_TOLERANCE_PX = 0.5f

/** How bad one label position is, see [LabelInspector.score]. */
internal data class LabelScore(
    val struck: Boolean,
    val crossed: Int,
    val competing: Boolean,
    val arrows: Int,
    val foreignLengthPx: Float,
    val ownDistancePx: Float,
)

/** Measures label boxes against the drawn model; strokes and arrowhead boxes are computed once. */
internal class LabelInspector(
    edges: List<FunctionEdge>,
    private val geometry: EdgeGeometry,
    private val obstacles: List<LineObstacle>,
) {
    private val strokes: Map<Int, StrokeGeometry> =
        geometry.bases.mapValues { (j, base) ->
            strokeGeometry(base, edges[j].quality.strokeStyle(), geometry.anchorSpacing[j] ?: Float.MAX_VALUE)
        }

    private val arrowBoxes: List<LabelBox> =
        strokes.values.map { s ->
            LabelBox(s.arrow.minOf { it.x }, s.arrow.minOf { it.y }, s.arrow.maxOf { it.x }, s.arrow.maxOf { it.y })
        }

    /**
     * Rates the label box [raw] (unpadded) of edge [edgeIndex]. Foreign crossings use the padded box;
     * struck-through, arrowheads and distances use [raw].
     */
    fun score(
        edgeIndex: Int,
        raw: LabelBox,
    ): LabelScore {
        val box = raw.inflate(LABEL_COLLISION_PAD_PX)
        val own = geometry.bases.getValue(edgeIndex)
        val ownDistance = boxDistance(raw, own)
        val ownSegment = nearestSegment(raw.centre(), own)
        var struck = false
        var crossed = 0
        var competing = false
        var length = 0f
        for (o in obstacles) {
            if (o.edgeIndex == edgeIndex) continue
            // Cheap reject: a line whose bounding box stays clear of the label and of its own-line gap
            // can neither cross, strike through nor compete.
            val reach = ownDistance + LABEL_COLLISION_PAD_PX + o.inflatePx + COMPETE_MARGIN_PX + raw.halfDiagonal()
            if (o.minX > raw.maxX + reach || o.maxX < raw.minX - reach) continue
            if (o.minY > raw.maxY + reach || o.maxY < raw.minY - reach) continue
            val inside = listOf(o).lengthInside(box, edgeIndex)
            length += inside
            if (inside > LABEL_LINE_EPSILON_PX) crossed++
            if (flatLength(o.points, raw) > STRUCK_FRACTION * (raw.maxX - raw.minX)) struck = true
            if (!competing) competing = competes(raw, own, ownSegment, ownDistance, o.points)
        }
        val arrows = arrowBoxes.count { raw.overlapAreaWith(it) > 0f }
        return LabelScore(struck, crossed, competing, arrows, length, ownDistance)
    }

    /**
     * Length of the drawn strokes of edge [edgeIndex] (including wave and double line) under the label
     * box [raw] grown by half the stroke width; with [flatOnly] only near-horizontal segments count.
     */
    fun ownLineLength(
        edgeIndex: Int,
        raw: LabelBox,
        flatOnly: Boolean,
    ): Float {
        val box = raw.inflate(STROKE_WIDTH_PX / 2f)
        var total = 0f
        for (path in strokes.getValue(edgeIndex).paths) {
            total +=
                if (flatOnly) {
                    flatLength(path, box)
                } else {
                    (0 until path.size - 1).fold(0f) { sum, i -> sum + clipSegmentLength(path[i], path[i + 1], box) }
                }
        }
        return total
    }

    /** The own-line rule for moving the label of edge [edgeIndex] from [current] to [candidate]. */
    fun ownLineAllowed(
        edgeIndex: Int,
        candidate: LabelBox,
        current: LabelBox,
        beside: Boolean,
    ): Boolean =
        ownLineAllowed(
            total = ownLineLength(edgeIndex, candidate, flatOnly = false),
            flat = ownLineLength(edgeIndex, candidate, flatOnly = true),
            totalBefore = ownLineLength(edgeIndex, current, flatOnly = false),
            flatBefore = ownLineLength(edgeIndex, current, flatOnly = true),
            beside = beside,
        )
}

private fun flatLength(
    line: List<Point>,
    box: LabelBox,
): Float {
    var total = 0f
    for (i in 0 until line.size - 1) {
        val u = line[i]
        val v = line[i + 1]
        if (abs(v.y - u.y) <= FLAT_SLOPE * abs(v.x - u.x)) total += clipSegmentLength(u, v, box)
    }
    return total
}

/**
 * A second repair pass over the greedy [placements], one edge after the other in declaration order.
 * Only labels that a foreign line crosses (or strikes through) and that are not truncated are
 * reconsidered: first places beside the own route, then the levels 0..3 around its midpoint. A
 * candidate is taken only if it overlaps no other label (at its current place) or node, is not struck
 * through where the old place was not, is crossed by no more foreign lines, does not end up with a
 * competing foreign line, covers no more arrowheads, stays within [MAX_OWN_DISTANCE_PX] of its route
 * (or the old distance), covers no more of its own line than before and improves "struck" or
 * "crossed". Among those the best (struck, crossed, foreign length) wins, ties keep candidate order.
 * This reduces crossings; it does not guarantee that a label reads unambiguously.
 */
internal fun FunctionModel.repairLabels(
    result: LayoutResult,
    geometry: EdgeGeometry,
    obstacles: List<LineObstacle>,
    placements: Map<Int, EdgeLabelPlacement>,
): Map<Int, EdgeLabelPlacement> {
    val out = LinkedHashMap(placements)
    val inspector = LabelInspector(edges, geometry, obstacles)
    val nodeBoxes = result.nodes.values.map { it.bounds.toLabelBox() }
    val inflateByEdge = obstacles.associate { it.edgeIndex to it.inflatePx }

    for (index in placements.keys) {
        val current = out.getValue(index)
        if (current.truncated) continue
        val currentBox = edgeLabelBoxAt(current.text, current.centerX, current.baselineY)
        val now = inspector.score(index, currentBox)
        if (now.crossed == 0 && !now.struck) continue

        val others =
            out.entries
                .filter { it.key != index }
                .map { edgeLabelBoxAt(it.value.text, it.value.centerX, it.value.baselineY) }
                .map { it.inflate(LABEL_COLLISION_PAD_PX) }
        val base = geometry.bases.getValue(index)
        val box0 = edgeLabelBoxAt(current.text, 0f, 0f)

        var best: Point? = null
        var bestScore: LabelScore? = null

        fun consider(
            p: Point,
            beside: Boolean,
        ) {
            val raw = edgeLabelBoxAt(current.text, p.x, p.y)
            val padded = raw.inflate(LABEL_COLLISION_PAD_PX)
            if (others.any { padded.overlapAreaWith(it) > 0f } || nodeBoxes.any { padded.overlapAreaWith(it) > 0f }) {
                return
            }
            if (!inspector.ownLineAllowed(index, raw, currentBox, beside)) return
            val score = inspector.score(index, raw)
            if (!acceptable(score, now)) return
            val incumbent = bestScore
            if (incumbent == null || SCORE_ORDER.compare(score, incumbent) < 0) {
                best = p
                bestScore = score
            }
        }

        sideCandidates(base, box0, inflateByEdge.getValue(index)).forEach { consider(it, beside = true) }
        levelCandidates(base, box0).forEach { consider(it, beside = false) }
        best?.let { out[index] = current.copy(centerX = it.x, baselineY = it.y) }
    }
    return out
}

private val SCORE_ORDER: Comparator<LabelScore> =
    compareBy({ it.struck }, { it.crossed }, { it.foreignLengthPx })

/**
 * Whether a candidate covering [total] px of its own line, [flat] px of it near-horizontal, is
 * allowed: beside the route it must stay clear of it; on a level place it must cover neither more
 * of it nor more flat parts than the old place did ([totalBefore], [flatBefore]).
 */
internal fun ownLineAllowed(
    total: Float,
    flat: Float,
    totalBefore: Float,
    flatBefore: Float,
    beside: Boolean,
): Boolean =
    if (beside) {
        total <= OWN_LINE_TOLERANCE_PX
    } else {
        total <= totalBefore + OWN_LINE_TOLERANCE_PX && flat <= flatBefore + OWN_LINE_TOLERANCE_PX
    }

/** The hard conditions: nowhere worse than [now], and better in "struck" or "crossed". */
internal fun acceptable(
    score: LabelScore,
    now: LabelScore,
): Boolean {
    if (score.struck && !now.struck) return false
    if (score.crossed > now.crossed || score.competing || score.arrows > now.arrows) return false
    if (score.ownDistancePx > max(now.ownDistancePx, MAX_OWN_DISTANCE_PX)) return false
    return score.struck != now.struck || score.crossed != now.crossed
}

/**
 * Baseline positions that put the label box beside the route at each of [SIDE_POSITIONS]: the upper
 * side first (the right side of a vertical segment), then the other one.
 */
private fun sideCandidates(
    base: List<Point>,
    box0: LabelBox,
    inflatePx: Float,
): List<Point> {
    val width = box0.maxX - box0.minX
    val height = box0.maxY - box0.minY
    val length = base.arcLength()
    val out = ArrayList<Point>(2 * SIDE_POSITIONS.size)
    for (t in SIDE_POSITIONS) {
        if (t != 0.5f && min(t, 1f - t) * length < MIN_END_DISTANCE_PX) continue
        val prefix = base.prefixByLength(length * t)
        if (prefix.size < 2) continue
        val at = prefix.last()
        val previous = prefix[prefix.size - 2]
        val segment = hypot(at.x - previous.x, at.y - previous.y)
        if (!(segment > 0f && segment.isFinite())) continue
        var nx = -(at.y - previous.y) / segment
        var ny = (at.x - previous.x) / segment
        val vertical = abs(ny) < 1e-3f
        if ((!vertical && ny > 0f) || (vertical && nx < 0f)) {
            nx = -nx
            ny = -ny
        }
        val distance = abs(nx) * width / 2f + abs(ny) * height / 2f + inflatePx + SIDE_GAP_PX
        for (side in floatArrayOf(1f, -1f)) {
            val centreY = at.y + side * ny * distance
            out += Point(at.x + side * nx * distance, centreY - (box0.minY + box0.maxY) / 2f)
        }
    }
    return out
}

/** The greedy search's baseline positions around the midpoint, levels 0..3 (candidates 0..6). */
private fun levelCandidates(
    base: List<Point>,
    box0: LabelBox,
): List<Point> {
    val step = max(EDGE_LABEL_STACK_STEP_PX, box0.maxY - box0.minY + 2f * LABEL_COLLISION_PAD_PX)
    val mid = midpointOf(base)
    return (0..LABEL_LINE_SEARCH_MAX_CANDIDATE).map { c ->
        val sign = if (c % 2 == 1) -1f else 1f
        Point(mid.x, mid.y - EDGE_LABEL_BASE_OFFSET_PX + sign * ((c + 1) / 2) * step)
    }
}

private fun LabelBox.halfDiagonal(): Float = hypot(maxX - minX, maxY - minY) / 2f

private fun LabelBox.centre(): Point = Point((minX + maxX) / 2f, (minY + maxY) / 2f)

/** Shortest distance between [box] and the polyline [line]; `0f` if the line enters the box. */
internal fun boxDistance(
    box: LabelBox,
    line: List<Point>,
): Float {
    val corners =
        listOf(
            Point(box.minX, box.minY),
            Point(box.maxX, box.minY),
            Point(box.minX, box.maxY),
            Point(box.maxX, box.maxY),
        )
    var best = Float.MAX_VALUE
    for (i in 0 until line.size - 1) {
        val a = line[i]
        val b = line[i + 1]
        if (!(a.x.isFinite() && a.y.isFinite() && b.x.isFinite() && b.y.isFinite())) continue
        if (clipSegmentLength(a, b, box) > 0f) return 0f
        for (c in corners) {
            val n = nearestOn(c, a, b)
            best = min(best, hypot(c.x - n.x, c.y - n.y))
        }
        for (p in listOf(a, b)) {
            val dx = max(0f, max(box.minX - p.x, p.x - box.maxX))
            val dy = max(0f, max(box.minY - p.y, p.y - box.maxY))
            best = min(best, hypot(dx, dy))
        }
    }
    return best
}

/** The point of segment [a]-[b] closest to [p]; [a] for a zero-length segment. */
private fun nearestOn(
    p: Point,
    a: Point,
    b: Point,
): Point {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val q = dx * dx + dy * dy
    val t = if (q == 0f) 0f else (((p.x - a.x) * dx + (p.y - a.y) * dy) / q).coerceIn(0f, 1f)
    return Point(a.x + t * dx, a.y + t * dy)
}

/** Index of the segment of [line] closest to [p] (the first one on ties). */
private fun nearestSegment(
    p: Point,
    line: List<Point>,
): Int {
    var segment = 0
    var best = Float.MAX_VALUE
    for (i in 0 until line.size - 1) {
        val n = nearestOn(p, line[i], line[i + 1])
        val d = hypot(p.x - n.x, p.y - n.y)
        if (d < best) {
            best = d
            segment = i
        }
    }
    return segment
}

private fun cross(
    o: Point,
    a: Point,
    b: Point,
): Float = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

/**
 * True if the foreign line makes the label ambiguous: it runs between the label centre and the own
 * route, or runs parallel to the own segment at least as close to the label (within
 * [COMPETE_MARGIN_PX]).
 */
private fun competes(
    box: LabelBox,
    own: List<Point>,
    ownSegment: Int,
    ownDistancePx: Float,
    foreign: List<Point>,
): Boolean {
    val c = box.centre()
    val n = nearestOn(c, own[ownSegment], own[ownSegment + 1])
    val ox = own[ownSegment + 1].x - own[ownSegment].x
    val oy = own[ownSegment + 1].y - own[ownSegment].y
    val ownLength = hypot(ox, oy)
    for (i in 0 until foreign.size - 1) {
        val u = foreign[i]
        val v = foreign[i + 1]
        if (cross(c, n, u) * cross(c, n, v) < 0f && cross(u, v, c) * cross(u, v, n) < 0f) return true
        val length = hypot(v.x - u.x, v.y - u.y)
        if (!(length > 0f && ownLength > 0f)) continue
        val cos = abs((v.x - u.x) * ox + (v.y - u.y) * oy) / (length * ownLength)
        if (cos > PARALLEL_COS && boxDistance(box, listOf(u, v)) < ownDistancePx + COMPETE_MARGIN_PX) return true
    }
    return false
}
