package dev.ktriz.script

/**
 * The outcome of [KtrizScriptHost.check]/[KtrizScriptHost.checkSource]: a script was compiled,
 * **nothing was executed**. A separate type on purpose -- adding a case to [KtrizScriptOutcome]
 * would break every exhaustive `when` over it.
 *
 * "It compiles" says neither that the script is safe nor that it runs without errors.
 */
sealed interface KtrizCheckOutcome {
    /** Compiled; nothing was executed. */
    data class Ok(
        val warnings: List<ScriptDiagnosticView>,
    ) : KtrizCheckOutcome

    /** The script does not compile. Holds at least one entry of severity `"ERROR"`. */
    data class CompilationError(
        val diagnostics: List<ScriptDiagnosticView>,
    ) : KtrizCheckOutcome

    /** The source file was rejected before anything was compiled; same codes as [KtrizScriptOutcome.SourceRejected]. */
    data class SourceRejected(
        val code: String,
        val message: String,
    ) : KtrizCheckOutcome

    /**
     * The compiler itself failed (stack, memory, internal error) --
     * [KtrizScriptOutcomeCodes.COMPILER_FAILURE]. Not a statement about the script's correctness,
     * so there is nothing to repair in a diagnostic.
     */
    data class CompilerFailure(
        val exceptionClass: String,
    ) : KtrizCheckOutcome
}
