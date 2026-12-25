package dev.ktriz

/**
 * Marks declarations that are public only because several kTRIZ modules share them. They are not
 * part of the supported API.
 */
@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "Shared between kTRIZ modules only; may change or vanish in any release.",
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
public annotation class KtrizInternalApi
