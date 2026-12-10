package com.funkeropt.safety

/** Central confirmation and backup policy. UI code must call this before a write operation. */
object OperationSafety {
    enum class Risk { READ_ONLY, CREATE_OUTPUT, MODIFY_EXISTING, DELETE, BULK_MODIFY, EXECUTE_PLUGIN }
    enum class Decision { ALLOW, REQUIRE_CONFIRMATION, REQUIRE_BACKUP_AND_CONFIRMATION, BLOCK }

    data class Request(
        val risk: Risk,
        val touchesOriginalMod: Boolean,
        val hasVerifiedBackup: Boolean,
        val userConfirmed: Boolean,
        val isTestSandbox: Boolean = false
    )

    fun evaluate(request: Request): Decision {
        if (request.isTestSandbox && request.touchesOriginalMod) return Decision.BLOCK
        if (request.risk == Risk.READ_ONLY) return Decision.ALLOW
        if (request.risk == Risk.EXECUTE_PLUGIN) return if (request.userConfirmed) Decision.REQUIRE_BACKUP_AND_CONFIRMATION else Decision.BLOCK
        if (request.touchesOriginalMod && request.risk in setOf(Risk.MODIFY_EXISTING, Risk.DELETE, Risk.BULK_MODIFY)) {
            if (!request.hasVerifiedBackup) return Decision.REQUIRE_BACKUP_AND_CONFIRMATION
            if (!request.userConfirmed) return Decision.REQUIRE_CONFIRMATION
        }
        if (request.risk in setOf(Risk.DELETE, Risk.BULK_MODIFY) && !request.userConfirmed) return Decision.REQUIRE_CONFIRMATION
        return Decision.ALLOW
    }

    fun confirmationSummary(operation: String, paths: List<String>): String = buildString {
        append("العملية: ").append(operation).append('\n')
        append("عدد العناصر المتأثرة: ").append(paths.size).append('\n')
        paths.take(20).forEach { append("• ").append(it).append('\n') }
        if (paths.size > 20) append("• و").append(paths.size - 20).append(" عناصر أخرى\n")
        append("لن يتم التنفيذ قبل موافقتك الصريحة.")
    }
}
