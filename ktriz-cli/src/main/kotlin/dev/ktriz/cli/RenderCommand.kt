package dev.ktriz.cli

import dev.ktriz.json.KtrizModelJson
import dev.ktriz.json.ModelDocument
import dev.ktriz.json.ModelFormatException
import dev.ktriz.mcp.echoSafe
import dev.ktriz.render.kuml.renderSvg
import java.io.File
import java.io.IOException

private fun failure(message: String): Int {
    System.err.println("error: $message")
    return 1
}

/**
 * `ktriz render`: SVG of a `ktriz-model` JSON file on stdout, as UTF-8 bytes. The file is data:
 * it is never compiled or run, and nothing here touches the script host.
 */
internal fun runRender(command: CliCommand.Render): Int {
    val file = File(command.modelPath)
    if (!file.isFile || !file.canRead()) return failure("cannot read model file '${echoSafe(command.modelPath)}'")
    val document =
        try {
            // Bounded read: the length of the file is not trusted.
            val bytes = file.inputStream().use { it.readNBytes(KtrizModelJson.MAX_DOCUMENT_BYTES + 1) }
            KtrizModelJson.decode(bytes)
        } catch (e: IOException) {
            return failure("cannot read model file '${echoSafe(command.modelPath)}'")
        } catch (e: ModelFormatException) {
            return failure("invalid model: ${e.message}")
        }
    val render: () -> String =
        when (document) {
            is ModelDocument.OfFunctionModel -> ({ document.value.renderSvg() })
            is ModelDocument.OfSuField -> ({ document.value.renderSvg() })
            is ModelDocument.OfContradiction,
            is ModelDocument.OfPhysicalContradiction,
            -> return failure("a contradiction cannot be rendered; only function_model and su_field can")
        }
    val svg =
        try {
            withStdoutToStderr(render)
        } catch (e: Throwable) {
            return failure("rendering failed (${e::class.simpleName})")
        }
    val bytes = svg.toByteArray(Charsets.UTF_8)
    System.out.write(bytes, 0, bytes.size)
    System.out.flush()
    return 0
}
