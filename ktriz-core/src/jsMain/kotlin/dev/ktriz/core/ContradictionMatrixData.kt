package dev.ktriz.core

public actual class ContradictionMatrixData internal constructor(
    private val cells: Map<Pair<Int, Int>, List<InventivePrinciple>>,
    public actual val provenance: String,
) {
    public actual fun lookup(contradiction: Contradiction): List<InventivePrinciple> =
        cells[contradiction.improving.id to contradiction.worsening.id].orEmpty()

    public actual val populatedCellCount: Int get() = cells.size
}
