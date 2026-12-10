package com.funkeropt.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class TerminalPathGuardTest {
    private val guard = TerminalPathGuard()

    @Test fun resolvesRelativePathFromCurrentDirectory() {
        val result = guard.resolve(listOf("images"), "characters/bf")
        assertEquals(listOf("images", "characters", "bf"), result.segments)
        assertEquals("/images/characters/bf", result.displayPath)
    }

    @Test fun rejectsParentTraversal() {
        try {
            guard.resolve(listOf("images"), "../outside")
            fail("Expected path traversal to be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun rejectsAbsolutePaths() {
        try {
            guard.resolve(emptyList(), "/storage/emulated/0")
            fail("Expected absolute path to be rejected")
        } catch (_: IllegalArgumentException) { }
    }
}
