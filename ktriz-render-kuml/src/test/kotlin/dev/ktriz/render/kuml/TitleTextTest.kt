package dev.ktriz.render.kuml

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

// The model types cap names at 200 characters, so the 512-character tooltip cap can only be
// exercised here, on the internal function both renderers use.
class TitleTextTest :
    StringSpec({
        "a title up to 512 characters is kept, a longer one is cut with an ellipsis" {
            val max = "X".repeat(512)
            titleTextFor(max) shouldBe max
            titleTextFor(max + "X") shouldBe "$max…"
            titleTextFor("X".repeat(5_000)).length shouldBe 513
        }
    })
