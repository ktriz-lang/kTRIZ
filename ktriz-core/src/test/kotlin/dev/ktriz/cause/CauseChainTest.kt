package dev.ktriz.cause

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

private fun rejected(block: CauseChainBuilder.() -> CauseGroup): String =
    shouldThrow<IllegalArgumentException> { causeChain("Target", block) }.message!!

private fun CauseChainBuilder.open(text: String): Cause = rootCause(text, end = ChainEnd.OPEN)

/** [count] causes, all direct causes of the target. */
private fun wide(count: Int): CauseChain =
    causeChain("Target") {
        val all = List(count) { open("c$it") }
        anyOf(all[0], all[1], *all.drop(2).toTypedArray())
    }

/** [links] links: 90 root causes, intermediates using them, and the target. */
private fun linked(links: Int): CauseChain =
    causeChain("Target") {
        val roots = List(90) { open("r$it") }
        val all = anyOf(roots[0], roots[1], *roots.drop(2).toTypedArray())
        val first = cause("a", all)
        val second = cause("b", all)
        val third = cause("c", all)
        // Three groups of 90 and the four links of the target.
        val rest = links - 3 * 90 - 4
        val fourth = cause("d", anyOf(roots[0], roots[1], *roots.subList(2, rest).toTypedArray()))
        anyOf(first, second, third, fourth)
    }

class CauseChainTest :
    StringSpec({
        "causes are listed breadth first from the target, and a shared cause once" {
            lateinit var shared: Cause
            val chain =
                causeChain("Target") {
                    shared = open("shared")
                    val deep = open("deep")
                    val left = cause("left", because = allOf(shared, deep))
                    val right = cause("right", because = only(shared))
                    anyOf(left, right)
                }
            chain.causes.map { it.text } shouldContainExactly listOf("left", "right", "shared", "deep")
            chain.target shouldBe "Target"
            chain.because.logic shouldBe CauseLogic.OR
            val (left, right) = chain.because.causes.map { it as Cause.Intermediate }
            left.because.logic shouldBe CauseLogic.AND
            right.because.logic shouldBe CauseLogic.SINGLE
            right.because.causes.single() shouldBe shared
            (shared as Cause.Root).end shouldBe ChainEnd.OPEN
        }

        "blank and too long texts are rejected, for the target too" {
            rejected { only(open(" ")) } shouldContain "Cause must not be blank"
            rejected { only(open("x".repeat(201))) } shouldContain "maximum length of 200"
            shouldThrow<IllegalArgumentException> { causeChain("") { only(open("a")) } }
                .message!! shouldContain "target must not be blank"
            shouldThrow<IllegalArgumentException> { causeChain("x".repeat(201)) { only(open("a")) } }
            causeChain("x".repeat(200)) { only(open("y".repeat(200))) }.causes.size shouldBe 1
        }

        "a text is used once, ignoring case and surrounding spaces, and never repeats the target" {
            rejected { allOf(open("a"), open("a")) } shouldContain "already declared: reuse its val"
            rejected { allOf(open("Rust"), open("  rUST ")) } shouldContain "circle"
            rejected { only(open(" TARGET ")) } shouldContain "repeats the target"
        }

        "a long text is echoed shortened" {
            val long = "y".repeat(150)
            val message = rejected { allOf(open(long), open(long)) }
            message shouldContain "y".repeat(64) + "..."
            message shouldNotContain "y".repeat(65)
        }

        "a group names a cause once" {
            rejected {
                val a = open("a")
                allOf(a, a)
            } shouldContain "twice in one group"
            rejected {
                val a = open("a")
                anyOf(a, open("b"), a)
            } shouldContain "twice in one group"
        }

        "a cause of another chain is rejected, directly and inside a group" {
            lateinit var foreign: Cause
            lateinit var foreignGroup: CauseGroup
            causeChain("Other") {
                foreign = open("a")
                only(foreign).also { foreignGroup = it }
            }
            rejected { only(foreign) } shouldContain "another cause chain"
            rejected {
                open("a")
                only(foreign)
            } shouldContain "another cause chain"
            rejected { only(cause("b", because = only(foreign))) } shouldContain "another cause chain"
            rejected { foreignGroup } shouldContain "another cause chain"
            rejected { only(cause("b", because = foreignGroup)) } shouldContain "another cause chain"
        }

        "every declared cause has to reach the target" {
            rejected {
                val used = open("used")
                open("first stray")
                open("second stray")
                only(used)
            } shouldContain "'first stray' is not connected"
        }

        "a chain takes 100 causes, not 101" {
            wide(MAX_CAUSES).causes.size shouldBe 100
            shouldThrow<IllegalArgumentException> { wide(101) }.message!! shouldContain "at most 100 causes"
        }

        "a chain takes 300 links, not 301" {
            val full = linked(MAX_CAUSE_LINKS)
            val inner = full.causes.filterIsInstance<Cause.Intermediate>().sumOf { it.because.causes.size }
            inner + full.because.causes.size shouldBe 300
            shouldThrow<IllegalArgumentException> { linked(301) }.message!! shouldContain "at most 300 links"
        }

        "toString does not walk the graph" {
            val chain = causeChain("Target") { only(cause("mid", because = only(open("root")))) }
            chain.toString() shouldBe "CauseChain(target=Target, causes=2)"
            chain.causes.first().toString() shouldBe "mid"
        }
    })
