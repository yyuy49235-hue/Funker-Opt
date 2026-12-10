package com.funkeropt.safety

import org.junit.Assert.assertEquals
import org.junit.Test

class OperationSafetyTest {
    @Test fun readOnlyIsAllowedWithoutConfirmation() {
        assertEquals(OperationSafety.Decision.ALLOW, OperationSafety.evaluate(
            OperationSafety.Request(OperationSafety.Risk.READ_ONLY, false, false, false)
        ))
    }

    @Test fun modifyingOriginalRequiresBackupFirst() {
        assertEquals(OperationSafety.Decision.REQUIRE_BACKUP_AND_CONFIRMATION, OperationSafety.evaluate(
            OperationSafety.Request(OperationSafety.Risk.MODIFY_EXISTING, true, false, false)
        ))
    }

    @Test fun modifyingOriginalRequiresExplicitConfirmationAfterBackup() {
        assertEquals(OperationSafety.Decision.REQUIRE_CONFIRMATION, OperationSafety.evaluate(
            OperationSafety.Request(OperationSafety.Risk.MODIFY_EXISTING, true, true, false)
        ))
    }

    @Test fun confirmedModificationWithBackupIsAllowed() {
        assertEquals(OperationSafety.Decision.ALLOW, OperationSafety.evaluate(
            OperationSafety.Request(OperationSafety.Risk.MODIFY_EXISTING, true, true, true)
        ))
    }

    @Test fun testModeCannotTouchRealMod() {
        assertEquals(OperationSafety.Decision.BLOCK, OperationSafety.evaluate(
            OperationSafety.Request(OperationSafety.Risk.MODIFY_EXISTING, true, true, true, isTestSandbox = true)
        ))
    }

    @Test fun deleteAlwaysNeedsConfirmation() {
        assertEquals(OperationSafety.Decision.REQUIRE_CONFIRMATION, OperationSafety.evaluate(
            OperationSafety.Request(OperationSafety.Risk.DELETE, false, false, false)
        ))
    }
}
