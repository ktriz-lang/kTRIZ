package dev.ktriz.tests

import kotlin.time.Duration.Companion.minutes

/** Generous on purpose: every case starts the Kotlin compiler, and CI runners are slow. */
internal val TIMEOUT = 3.minutes
