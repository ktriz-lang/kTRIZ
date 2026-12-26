package dev.ktriz.core

/**
 * An immutable, parsed contradiction matrix: `(improving, worsening) -> ordered principles`. Row =
 * improving parameter, column = worsening parameter.
 *
 * On the JVM, `parse` reads a matrix of your own; other platforms serve the bundled classical
 * matrix only.
 */
public expect class ContradictionMatrixData {
    /** Human-readable origin of this data, surfaced for attribution/audit. */
    public val provenance: String

    /** Number of populated cells. */
    public val populatedCellCount: Int

    /**
     * Deterministic, pure lookup. An empty list means "this matrix holds no cell for this
     * pair" -- a legitimate result, never an error.
     */
    public fun lookup(contradiction: Contradiction): List<InventivePrinciple>
}
