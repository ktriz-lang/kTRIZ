package dev.ktriz.tests

import dev.ktriz.script.KtrizCheckOutcome
import dev.ktriz.script.KtrizScriptHost
import dev.ktriz.script.KtrizScriptOutcome
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.nio.file.Files

/** Script statements that create [marker] when they actually run. */
private fun touch(marker: File) = "java.io.File(\"${marker.invariantSeparatorsPath}\").createNewFile()"

private val executionVectors: Map<String, (File) -> String> =
    mapOf(
        "top-level call" to { m -> touch(m) },
        "object init" to { m -> "object O { init { ${touch(m)} }; val x = 1 }\nO.x" },
        "enum init" to { m -> "enum class E { A; companion object { init { ${touch(m)} } } }\nE.A" },
        "companion init" to { m -> "class C { companion object { val x = ${touch(m)} } }\nC.x" },
        "property initializer" to { m -> "val x = ${touch(m)}" },
        "by lazy" to { m -> "val x by lazy { ${touch(m)} }\nx" },
        "annotation constructor" to { m ->
            "annotation class Mark(val x: Int)\n@Mark(1) class C\n" +
                "class D { init { ${touch(m)} } }\nD()"
        },
        "system property" to { m -> "System.setProperty(\"ktriz.check.probe\", \"x\")\n${touch(m)}" },
    )

class KtrizScriptCheckTest :
    FunSpec({
        fun marker() = File(Files.createTempDirectory("ktriz-check").toFile(), "ran")

        test("a valid script is Ok and a warning stays Ok") {
            KtrizScriptHost.checkSource("val x = 1") shouldBe KtrizCheckOutcome.Ok(emptyList())
            val warned = KtrizScriptHost.checkSource("fun f(x: Int) = x as Int")
            val ok = warned.shouldBeInstanceOf<KtrizCheckOutcome.Ok>()
            ok.warnings.shouldNotBeEmpty()
            ok.warnings.first().severity shouldBe "WARNING"
        }

        test("a typo is a CompilationError with the same position as evalSource") {
            val code = "val a = 1\nval p = EngineeringParameter.STRENGHT"
            val checked = KtrizScriptHost.checkSource(code).shouldBeInstanceOf<KtrizCheckOutcome.CompilationError>()
            val evaluated = KtrizScriptHost.evalSource(code).shouldBeInstanceOf<KtrizScriptOutcome.CompilationError>()
            checked.diagnostics shouldBe evaluated.diagnostics
            checked.diagnostics.first().line shouldBe 2
        }

        test("check(path) applies the same source gate as eval(path)") {
            val dir = Files.createTempDirectory("ktriz-gate").toFile()
            val big =
                File(dir, "big.ktriz.kts").apply {
                    writeText(" ".repeat(KtrizScriptHost.MAX_SCRIPT_BYTES.toInt() + 1))
                }
            listOf("", "  ", "https://example.invalid/a.ktriz.kts", "file:/x", dir.path, "$dir/missing", big.path)
                .forEach { path ->
                    val evaluated = KtrizScriptHost.eval(path).shouldBeInstanceOf<KtrizScriptOutcome.SourceRejected>()
                    KtrizScriptHost.check(path) shouldBe
                        KtrizCheckOutcome.SourceRejected(evaluated.code, evaluated.message)
                }
        }

        test("check(path) compiles a file without running it") {
            val ran = marker()
            val script = File(ran.parentFile, "a.ktriz.kts").apply { writeText(touch(ran)) }
            KtrizScriptHost.check(script.path).shouldBeInstanceOf<KtrizCheckOutcome.Ok>()
            ran.exists() shouldBe false
        }

        executionVectors.forEach { (name, code) ->
            test("check runs no code: $name (and eval of the same script does)") {
                val checkedMarker = marker()
                KtrizScriptHost.checkSource(code(checkedMarker)).shouldBeInstanceOf<KtrizCheckOutcome.Ok>()
                checkedMarker.exists() shouldBe false

                // Positive control: without it, a vector that never fires would prove nothing.
                val evaluatedMarker = marker()
                KtrizScriptHost.evalSource(code(evaluatedMarker)).shouldBeInstanceOf<KtrizScriptOutcome.Success>()
                evaluatedMarker.exists() shouldBe true
            }
        }

        test("IntrinsicConstEvaluation with Suppress does not make the compiler run code") {
            val ran = marker()
            val code =
                """
                @file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")
                @kotlin.internal.IntrinsicConstEvaluation
                fun evil(): String { ${touch(ran)}; return "x" }
                const val C = evil()
                annotation class Mark(val s: String)
                @Mark(evil()) class D
                """.trimIndent()
            KtrizScriptHost.checkSource(code).shouldBeInstanceOf<KtrizCheckOutcome.CompilationError>()
            ran.exists() shouldBe false
        }

        test("dependency, repository, import and compiler-option annotations do not resolve or connect") {
            ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
                val url = "http://127.0.0.1:${server.localPort}/"
                listOf(
                    "@file:DependsOn(\"evil:evil:1.0\")",
                    "@file:Repository(\"$url\")",
                    "@file:Repository(\"$url\")\n@file:DependsOn(\"evil:evil:1.0\")",
                    "@file:Import(\"${url}x.ktriz.kts\")",
                    "@file:CompilerOptions(\"-Xplugin=$url\")",
                    "@file:kotlin.script.experimental.dependencies.DependsOn(\"evil:evil:1.0\")",
                    "@file:kotlin.script.experimental.dependencies.Repository(\"$url\")",
                    "@file:org.jetbrains.kotlin.mainKts.Import(\"x.kts\")",
                    "@file:org.jetbrains.kotlin.mainKts.CompilerOptions(\"-nowarn\")",
                ).forEach { annotation ->
                    KtrizScriptHost
                        .checkSource("$annotation\nval x = 1")
                        .shouldBeInstanceOf<KtrizCheckOutcome.CompilationError>()
                }
                server.soTimeout = 500
                val connected =
                    try {
                        server.accept().close()
                        true
                    } catch (_: SocketTimeoutException) {
                        false
                    }
                connected shouldBe false
            }
        }

        // Guard: adding one of these dependencies would let a script fetch and load code at
        // compile time.
        test("the script classpath has no dependency resolver and no foreign compiler plugin") {
            listOf(
                "kotlin.script.experimental.dependencies.DependsOn",
                "org.jetbrains.kotlin.mainKts.MainKtsScript",
            ).forEach { name ->
                runCatching { Class.forName(name) }.isFailure shouldBe true
            }
            val service = "META-INF/services/org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar"
            val jars =
                KtrizScriptCheckTest::class.java.classLoader
                    .getResources(service)
                    .toList()
                    .map { it.toString() }
            jars.shouldNotBeEmpty()
            jars.filterNot { "kotlin-scripting-compiler-embeddable" in it }.shouldBeEmpty()
        }

        test("a compiler stack overflow is a CompilerFailure, not a CompilationError") {
            val code = "val x = " + "(".repeat(20_000) + "1" + ")".repeat(20_000)
            val failure = KtrizScriptHost.checkSource(code).shouldBeInstanceOf<KtrizCheckOutcome.CompilerFailure>()
            failure.exceptionClass shouldContain "StackOverflowError"
        }
    })
