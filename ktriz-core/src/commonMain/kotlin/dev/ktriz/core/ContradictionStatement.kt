package dev.ktriz.core

import dev.ktriz.KtrizInternalApi

/**
 * A technical or physical contradiction; what a solution idea can answer. Implemented by
 * [Contradiction] and [dev.ktriz.physical.PhysicalContradiction] only; implementing it elsewhere
 * needs an opt-in and is not supported.
 */
@SubclassOptInRequired(KtrizInternalApi::class)
public interface ContradictionStatement
