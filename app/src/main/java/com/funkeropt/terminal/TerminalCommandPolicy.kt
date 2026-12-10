package com.funkeropt.terminal

/** Parser and guard for the app-scoped terminal. This is not Android's system shell. */
class TerminalCommandPolicy {
    enum class Risk { SAFE, WRITE, DESTRUCTIVE, EXECUTION, UNSUPPORTED }
    data class ParsedCommand(val command: String, val arguments: List<String>, val risk: Risk, val requiresConfirmation: Boolean)

    private val allowed = setOf("help", "pwd", "ls", "cd", "du", "stat", "find", "grep", "cp", "mv", "mkdir", "rm", "python", "pip", "pkg", "history", "clear")

    fun parse(line: String): ParsedCommand {
        val tokens = tokenize(line.trim())
        require(tokens.isNotEmpty()) { "اكتب أمرًا أولًا" }
        val command = tokens.first().lowercase()
        val args = tokens.drop(1)
        if (command !in allowed) return ParsedCommand(command, args, Risk.UNSUPPORTED, false)
        val unsafePath = args.any { argument ->
            argument.replace('\\', '/').split('/').any { it == ".." } ||
                (argument.startsWith('/') && !(command == "cd" && argument == "/")) ||
                argument.startsWith('~')
        }
        if (unsafePath) return ParsedCommand(command, args, Risk.UNSUPPORTED, false)
        val risk = when (command) {
            "rm" -> Risk.DESTRUCTIVE
            "mv", "cp", "mkdir", "pip", "pkg" -> Risk.WRITE
            "python" -> Risk.EXECUTION
            else -> Risk.SAFE
        }
        return ParsedCommand(command, args, risk, risk in setOf(Risk.WRITE, Risk.DESTRUCTIVE, Risk.EXECUTION))
    }

    fun helpText(): String = """الأوامر المتاحة داخل مساحة التطبيق:
help, pwd, ls, cd, du, stat, find, grep, cp, mv, mkdir, rm, python, pip, pkg, history, clear

المسارات نسبية إلى مجلد عمل التطبيق المصرح به فقط. لا يوجد Root ولا وصول تلقائي إلى Android.
أوامر الحذف والكتابة وتشغيل السكربتات تتطلب تأكيدًا. تنفيذ Python يحتاج Runtime مثبتًا ومتاحًا.
لا تستخدم هذا الطرفية لتشغيل أوامر نظام Android."""

    private fun tokenize(line: String): List<String> {
        val result = ArrayList<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var escaped = false
        for (ch in line) {
            when {
                escaped -> { current.append(ch); escaped = false }
                ch == '\\' -> escaped = true
                quote != null && ch == quote -> quote = null
                quote != null -> current.append(ch)
                ch == '\'' || ch == '"' -> quote = ch
                ch.isWhitespace() -> if (current.isNotEmpty()) { result += current.toString(); current.clear() }
                else -> current.append(ch)
            }
        }
        require(quote == null) { "علامة اقتباس غير مغلقة" }
        if (escaped) current.append('\\')
        if (current.isNotEmpty()) result += current.toString()
        return result
    }
}
