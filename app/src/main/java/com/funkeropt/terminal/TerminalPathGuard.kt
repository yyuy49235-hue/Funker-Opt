package com.funkeropt.terminal

import java.util.Locale

/** Canonicalizes virtual workspace paths without touching Android filesystem paths. */
class TerminalPathGuard {
    data class Resolved(val segments: List<String>, val displayPath: String)

    fun resolve(current: List<String>, requested: String): Resolved {
        require(requested.isNotBlank()) { "المسار فارغ" }
        require(!requested.startsWith('/') && !requested.startsWith('~')) { "المسارات المطلقة غير مسموحة" }
        val result = if (requested == ".") current.toMutableList() else current.toMutableList()
        for (part in requested.replace('\\', '/').split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> throw IllegalArgumentException("الخروج من مجلد العمل غير مسموح")
                else -> {
                    require(part.none { it == '\u0000' || it == '\n' || it == '\r' })
                    require(!part.contains(':')) { "اسم مسار غير صالح" }
                    result += part
                }
            }
        }
        return Resolved(result, "/" + result.joinToString("/"))
    }

    fun isWithinWorkspace(path: Resolved): Boolean = path.segments.none { it == ".." }

    fun normalizeCommandName(command: String): String = command.trim().lowercase(Locale.ROOT)
}
