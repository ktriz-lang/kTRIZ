package dev.ktriz.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** The bundled matrix holds the same data on every platform. */
class MatrixParityTest {
    @Test
    fun sha256TestVectors() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            sha256Hex(ByteArray(0)),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256Hex("abc".encodeToByteArray()),
        )
    }

    @Test
    fun everyCellMatchesTheDigest() {
        val lines = StringBuilder()
        var cells = 0
        for (improving in EngineeringParameter.entries.sortedBy { it.id }) {
            for (worsening in EngineeringParameter.entries.sortedBy { it.id }) {
                if (improving == worsening) continue
                val principles =
                    ContradictionMatrix.lookup(contradiction(improving = improving, worsening = worsening))
                if (principles.isEmpty()) continue
                cells++
                lines.append("${improving.id},${worsening.id}:${principles.joinToString(" ") { "${it.id}" }}\n")
            }
        }
        assertEquals(1248, cells)
        assertEquals(
            "ab69e1f6ef65790bbbd3d1c87bc8c0b907f99294e00ef29dcb01e27b1862be52",
            sha256Hex(lines.toString().encodeToByteArray()),
        )
    }

    @Test
    fun metadata() {
        assertEquals(1248, ContradictionMatrix.populatedCellCount)
        assertEquals(1248, ContradictionMatrixSource.bundled().populatedCellCount)
        assertEquals(ContradictionMatrixSource.Origin.BUNDLED_CLASSICAL, ContradictionMatrix.origin)
        assertEquals(
            "Classical Altshuller 39x39 matrix, kTRIZ in-house reconciliation of four transcriptions " +
                "(at most three independent), 2026-09-02; see docs/matrix-provenance.adoc",
            ContradictionMatrix.provenance,
        )
        assertEquals(ContradictionMatrix.provenance, ContradictionMatrixSource.bundled().provenance)
    }

    @Test
    fun oneCellAndItsListIsReadOnly() {
        val principles =
            contradiction(
                improving = EngineeringParameter.WEIGHT_OF_MOVING_OBJECT,
                worsening = EngineeringParameter.STRENGTH,
            ).resolve()
        assertEquals(listOf(28, 27, 18, 40), principles.map { it.id })
        @Suppress("UNCHECKED_CAST")
        val mutable = principles as MutableList<InventivePrinciple>
        assertFailsWith<UnsupportedOperationException> { mutable.add(principles.first()) }
    }
}
