package dev.ktriz.dsl

/**
 * Scopes builder receivers so nested DSL calls (`component`/`useful`/`harmful`/
 * `insufficient`/`excessive`) cannot accidentally resolve against an outer builder -- the
 * standard `@DslMarker` pattern.
 *
 * Shared infrastructure, not a TRIZ domain concept -- lives in its own `dev.ktriz.dsl`
 * package rather than in `dev.ktriz.core` (the TRIZ parameter/principle/matrix domain
 * package) or next to a single builder. Used by [dev.ktriz.function.FunctionModelBuilder].
 * If another builder-style DSL appears (the planned ARIZ-workflow DSL is the likely
 * candidate), it belongs here too rather than minting a competing `@DslMarker`.
 */
@DslMarker
public annotation class KtrizDsl
