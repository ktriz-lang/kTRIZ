package dev.ktriz.core

import java.nio.charset.StandardCharsets

internal actual fun bundledText(name: String): String {
    val stream =
        ContradictionMatrixSource::class.java.getResourceAsStream(name)
            ?: error("Bundled resource '$name' is missing from the classpath. This is a packaging bug.")
    return stream.reader(StandardCharsets.UTF_8).use { it.readText() }
}
