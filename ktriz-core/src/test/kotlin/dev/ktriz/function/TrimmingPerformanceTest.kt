package dev.ktriz.function

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTimedValue

private const val COMPONENTS = 200
private const val EDGES = 500
private const val PAIRS = 8

private val PREFIX = "x".repeat(178)

/** "Aa" and "BB" have the same hash code, so all names built from them collide. */
private fun collidingName(index: Int): String =
    PREFIX + (0 until PAIRS).joinToString("") { if (index and (1 shl it) == 0) "Aa" else "BB" }

private fun plainName(index: Int): String = PREFIX + index.toString().padStart(2 * PAIRS, '0')

/** Every other component acts with the same verb on two objects, so each function has many carriers. */
private fun denseModel(name: (Int) -> String): FunctionModel =
    functionModel {
        val all = (0 until COMPONENTS).map { component(name(it)) }
        val (first, second) = all
        all
            .drop(2)
            .flatMap { source ->
                listOf<() -> Unit>(
                    { useful(from = source, to = first, verb = "moves") },
                    { useful(from = source, to = second, verb = "moves") },
                    { insufficient(from = source, to = first, verb = "moves") },
                )
            }.take(EDGES)
            .forEach { it() }
    }

private fun timedAnalysis(model: FunctionModel): Pair<TrimmingAnalysis, Duration> {
    val (analysis, duration) = measureTimedValue { model.trimmingAnalysis() }
    return analysis to duration
}

class TrimmingPerformanceTest :
    StringSpec({
        "names with colliding hash codes cost about as much as other names" {
            val colliding = denseModel(::collidingName)
            colliding.components
                .map { it.name.hashCode() }
                .distinct()
                .size shouldBe 1
            colliding.edges.size shouldBe EDGES

            val (plainResult, plain) = timedAnalysis(denseModel(::plainName))
            val (collidingResult, duration) = timedAnalysis(colliding)

            collidingResult.candidates.size shouldBe plainResult.candidates.size
            // Relative to the same model with other names; the margin absorbs a slow or busy machine.
            duration shouldBeLessThan plain * 5 + 500.milliseconds
        }
    })
