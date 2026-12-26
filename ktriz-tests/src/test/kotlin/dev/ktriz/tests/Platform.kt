package dev.ktriz.tests

/** For the few tests that need something the Windows file system or process model lacks. */
internal val IS_WINDOWS = System.getProperty("os.name").startsWith("Windows")
