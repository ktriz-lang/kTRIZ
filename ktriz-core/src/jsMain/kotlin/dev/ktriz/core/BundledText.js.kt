package dev.ktriz.core

internal actual fun bundledText(name: String): String =
    EMBEDDED_TEXTS[name]?.joinToString("")
        ?: error("Bundled resource '$name' is missing from the build. This is a packaging bug.")
