package com.funkeropt.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalCommandPolicyTest {
    private val policy = TerminalCommandPolicy()

    @Test fun parsesQuotedNamesAsSingleArgument() {
        val parsed = policy.parse("ls \"FNF vs Tricky\"")
        assertEquals("ls", parsed.command)
        assertEquals(listOf("FNF vs Tricky"), parsed.arguments)
    }

    @Test fun deleteIsMarkedDestructive() {
        val parsed = policy.parse("rm images/unused.png")
        assertEquals(TerminalCommandPolicy.Risk.DESTRUCTIVE, parsed.risk)
        assertTrue(parsed.requiresConfirmation)
    }

    @Test fun arbitraryShellCommandsAreUnsupported() {
        assertEquals(TerminalCommandPolicy.Risk.UNSUPPORTED, policy.parse("su").risk)
        assertEquals(TerminalCommandPolicy.Risk.UNSUPPORTED, policy.parse("am start").risk)
    }

    @Test fun parentTraversalIsRejectedEvenWhenEmbedded() {
        assertEquals(TerminalCommandPolicy.Risk.UNSUPPORTED, policy.parse("ls images/../scripts").risk)
    }

    @Test fun pythonIsExecutionRiskNotSystemShell() {
        assertEquals(TerminalCommandPolicy.Risk.EXECUTION, policy.parse("python task.py").risk)
    }
}
