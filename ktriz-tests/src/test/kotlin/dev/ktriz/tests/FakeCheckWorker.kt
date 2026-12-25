package dev.ktriz.tests

import java.io.File
import kotlin.system.exitProcess

/** Stands in for the compiler process in [KtrizMcpCheckScriptTest]; platform independent. */
object FakeCheckWorker {
    fun command(vararg args: String): List<String> =
        listOf(
            File(System.getProperty("java.home"), "bin/java").path,
            "-cp",
            System.getProperty("java.class.path"),
            FakeCheckWorker::class.java.name,
        ) + args

    @JvmStatic
    fun main(args: Array<String>) {
        when (args[0]) {
            // Never reads stdin: the parent must not block on the pipe.
            "sleep" -> Thread.sleep(args[1].toLong())
            "garbage" -> println("no json here")
            "incomplete" -> println("{\"valid\":true}")
            "flood" -> repeat(3 * 1024) { print("x".repeat(1024)) }
            "exit" -> exitProcess(args[1].toInt())
            "env" -> exitProcess(if (System.getenv("JAVA_TOOL_OPTIONS") == null) 9 else 10)
        }
    }
}
