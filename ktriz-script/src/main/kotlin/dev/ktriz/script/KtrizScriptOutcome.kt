package dev.ktriz.script

/**
 * Structured code family for the script layer. Never surfaced as a thrown exception or a raw
 * stack trace to a [KtrizScriptHost] caller -- always one of [KtrizScriptOutcome]'s structured
 * cases.
 */
public object KtrizScriptOutcomeCodes {
    public const val COMPILATION_ERROR: String = "KTRIZ-S-001"
    public const val RUNTIME_ERROR: String = "KTRIZ-S-002"
    public const val NOT_EVALUATED: String = "KTRIZ-S-003"

    /** The compiler itself failed during a check, see [KtrizCheckOutcome.CompilerFailure]. */
    public const val COMPILER_FAILURE: String = "KTRIZ-S-004"

    // SourceRejected sub-family -- KtrizScriptHost.eval(path)'s security gate.
    public const val SOURCE_BLANK_PATH: String = "KTRIZ-S-010"
    public const val SOURCE_REMOTE_URI: String = "KTRIZ-S-011"
    public const val SOURCE_NOT_FOUND: String = "KTRIZ-S-012"
    public const val SOURCE_NOT_A_FILE: String = "KTRIZ-S-013"
    public const val SOURCE_NOT_READABLE: String = "KTRIZ-S-014"
    public const val SOURCE_TOO_LARGE: String = "KTRIZ-S-015"
}

/**
 * One compiler diagnostic, reduced to what a CLI/JSON consumer needs. No internal
 * `kotlin.script.experimental.api.ScriptDiagnostic` ever leaves [KtrizScriptHost].
 */
public data class ScriptDiagnosticView(
    val severity: String,
    val message: String,
    val line: Int?,
    val column: Int?,
)

/**
 * The outcome of [KtrizScriptHost.eval]/[KtrizScriptHost.evalSource] -- never a thrown
 * exception or a raw stack trace, always one of these structured cases.
 */
public sealed interface KtrizScriptOutcome {
    /**
     * The script compiled and ran to completion without throwing. [returnValue] is `null` when
     * the script's last expression was `Unit` -- the normal case for a `println`-based script
     * such as the Hello World example (see [KtrizScript]'s KDoc). This is deliberately *not*
     * an error: unlike kSTEP's `*.kstep.kts` scripts, a `.ktriz.kts` script has no required
     * return type -- "success" here means "compiled and ran without throwing".
     */
    public data class Success(
        val returnValue: Any?,
        val returnTypeName: String?,
        /** Only non-null when the caller opted into `captureStdout = true`. */
        val capturedStdout: String?,
        /** `true` when [capturedStdout] hit the capture limit and later output was dropped. */
        val stdoutTruncated: Boolean = false,
    ) : KtrizScriptOutcome

    /**
     * [KtrizScriptOutcomeCodes.COMPILATION_ERROR] -- a syntax/type/`unresolved reference`
     * error. Holds at least one entry of severity `"ERROR"`. This is the
     * generate-compile-repair signal.
     */
    public data class CompilationError(
        val diagnostics: List<ScriptDiagnosticView>,
    ) : KtrizScriptOutcome

    /**
     * [KtrizScriptOutcomeCodes.RUNTIME_ERROR] -- the script threw at runtime. Carries only the
     * exception class and message, never a stack trace. The `require` violation thrown from
     * [dev.ktriz.core.Contradiction]'s `init` block lands here; its message is itself written
     * to double as a repair signal.
     */
    public data class RuntimeError(
        val message: String,
        val exceptionClass: String,
        val capturedStdout: String?,
        /** `true` when [capturedStdout] hit the capture limit and later output was dropped. */
        val stdoutTruncated: Boolean = false,
    ) : KtrizScriptOutcome

    /** [KtrizScriptOutcomeCodes.NOT_EVALUATED] -- the scripting host returned
     * `ResultValue.NotEvaluated`.
     */
    public data class NotEvaluated(
        val message: String,
    ) : KtrizScriptOutcome

    /**
     * [KtrizScriptOutcomeCodes.SOURCE_BLANK_PATH]/[KtrizScriptOutcomeCodes.SOURCE_REMOTE_URI]/
     * etc. -- the source file was rejected *before* anything was compiled or run. See
     * [KtrizScriptHost]'s security gate.
     */
    public data class SourceRejected(
        val code: String,
        val message: String,
    ) : KtrizScriptOutcome
}
