package com.funkeropt.terminal

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * App-scoped terminal subset over a granted SAF tree. It is deliberately not a system shell.
 * Mutating commands are parsed but blocked until backup/transaction support is connected.
 */
class SafeTerminalSession(context: Context, treeUri: Uri) {
    private val root = DocumentFile.fromTreeUri(context, treeUri)
        ?: throw IllegalStateException("مجلد العمل غير متاح")
    private val resolver: ContentResolver = context.contentResolver
    private val policy = TerminalCommandPolicy()
    private val paths = TerminalPathGuard()
    private var current = emptyList<String>()

    data class Output(val text: String, val command: String, val exitCode: Int = 0, val requiresConfirmation: Boolean = false)

    fun execute(line: String, confirmed: Boolean = false): Output {
        val parsedResult = runCatching { policy.parse(line) }
        val parsed = parsedResult.getOrNull() ?: return Output(
            parsedResult.exceptionOrNull()?.message ?: "أمر غير صالح", line, 2
        )
        return when (parsed.command) {
            "help" -> Output(policy.helpText(), line)
            "pwd" -> Output("/" + current.joinToString("/"), line)
            "clear" -> Output("", line)
            "cd" -> changeDirectory(parsed.arguments.firstOrNull() ?: "/")
            "ls" -> listDirectory(parsed.arguments.firstOrNull() ?: ".")
            "stat" -> stat(parsed.arguments.firstOrNull() ?: ".")
            "du" -> diskUsage(parsed.arguments.firstOrNull() ?: ".")
            "find" -> find(parsed.arguments.firstOrNull() ?: ".", parsed.arguments.getOrNull(1) ?: "")
            "grep" -> grep(parsed.arguments.getOrNull(0).orEmpty(), parsed.arguments.getOrNull(1).orEmpty())
            "history" -> Output("يتم حفظ سجل الأوامر في سجل العمليات عند ربط الواجهة.", line)
            "python", "pip", "pkg" -> Output(
                "بيئة Python ومدير الحزم غير مدمجين في هذا البناء بعد. لن يتم تمرير الأمر إلى نظام Android.", line, 127
            )
            "cp", "mv", "rm", "mkdir" -> {
                if (!confirmed) Output("الأمر يحتاج مراجعة المسار والتأكيد والنسخ الاحتياطي أولًا.", line, 3, true)
                else Output("تم رفض التنفيذ: طبقة المعاملات والنسخ الاحتياطي غير مربوطة بالطرفية في هذا الإصدار.", line, 126)
            }
            else -> Output("الأمر غير مدعوم داخل مساحة التطبيق.", line, 127)
        }
    }

    private fun changeDirectory(path: String): Output {
        val resolvedResult = runCatching { resolve(path) }
        val resolved = resolvedResult.getOrNull() ?: return Output(
            resolvedResult.exceptionOrNull()?.message ?: "مسار غير صالح", "cd", 2
        )
        val target = findDocument(resolved.segments) ?: return Output("المجلد غير موجود", "cd", 1)
        if (!target.isDirectory) return Output("المسار ليس مجلدًا", "cd", 1)
        current = resolved.segments
        return Output("/" + current.joinToString("/"), "cd")
    }

    private fun listDirectory(path: String): Output {
        val resolvedResult = runCatching { resolve(path) }
        val resolved = resolvedResult.getOrNull() ?: return Output(resolvedResult.exceptionOrNull()?.message ?: "مسار غير صالح", "ls", 2)
        val target = findDocument(resolved.segments) ?: return Output("المسار غير موجود", "ls", 1)
        if (!target.isDirectory) return Output(target.name ?: "<unnamed>", "ls")
        val childrenResult = runCatching { target.listFiles().take(2000) }
        val children = childrenResult.getOrNull() ?: return Output(
            "تعذر قراءة المجلد: ${childrenResult.exceptionOrNull()?.javaClass?.simpleName}", "ls", 1
        )
        val lines = children.sortedWith(compareByDescending<DocumentFile> { it.isDirectory }.thenBy { it.name.orEmpty() })
            .joinToString("\n") { child ->
                val marker = if (child.isDirectory) "[dir]" else "[file]"
                "$marker ${child.name ?: "<unnamed>"} ${if (child.isFile) child.length() else ""}"
            }
        return Output(lines.ifBlank { "(مجلد فارغ)" }, "ls")
    }

    private fun stat(path: String): Output {
        val resolvedResult = runCatching { resolve(path) }
        val resolved = resolvedResult.getOrNull() ?: return Output(
            resolvedResult.exceptionOrNull()?.message ?: "مسار غير صالح", "stat", 2
        )
        val target = findDocument(resolved.segments) ?: return Output("المسار غير موجود", "stat", 1)
        return Output(buildString {
            appendLine("Name: ${target.name}")
            appendLine("Type: ${if (target.isDirectory) "directory" else "file"}")
            appendLine("Size: ${target.length()} bytes")
            appendLine("Modified: ${target.lastModified()}")
            appendLine("Readable: ${target.canRead()}")
            append("Writable: ${target.canWrite()}")
        }, "stat")
    }

    private fun diskUsage(path: String): Output {
        val resolvedResult = runCatching { resolve(path) }
        val resolved = resolvedResult.getOrNull() ?: return Output(
            resolvedResult.exceptionOrNull()?.message ?: "مسار غير صالح", "du", 2
        )
        val target = findDocument(resolved.segments) ?: return Output("المسار غير موجود", "du", 1)
        var bytes = 0L
        var count = 0
        val queue = ArrayDeque<DocumentFile>()
        queue.add(target)
        while (queue.isNotEmpty() && count < 20_000) {
            val item = queue.removeFirst()
            count++
            if (item.isDirectory) runCatching { item.listFiles().forEach(queue::addLast) }
            else bytes += item.length().coerceAtLeast(0)
        }
        val suffix = if (queue.isNotEmpty()) " (نتيجة جزئية: حد 20000 عنصر)" else ""
        return Output("$bytes bytes · $count items$suffix", "du")
    }

    private fun find(path: String, query: String): Output {
        if (query.isBlank()) return Output("استخدم: find <folder> <name-fragment>", "find", 2)
        val resolvedResult = runCatching { resolve(path) }
        val resolved = resolvedResult.getOrNull() ?: return Output(
            resolvedResult.exceptionOrNull()?.message ?: "مسار غير صالح", "find", 2
        )
        val start = findDocument(resolved.segments) ?: return Output("المسار غير موجود", "find", 1)
        if (!start.isDirectory) return Output("ابدأ البحث من مجلد", "find", 2)
        val queue = ArrayDeque<Pair<DocumentFile, String>>()
        queue.add(start to resolved.displayPath)
        val matches = ArrayList<String>()
        var visited = 0
        while (queue.isNotEmpty() && visited < 20_000 && matches.size < 500) {
            val (dir, prefix) = queue.removeFirst()
            for (child in runCatching { dir.listFiles().toList() }.getOrDefault(emptyList())) {
                visited++
                val name = child.name.orEmpty()
                val childPath = "$prefix/$name".replace("//", "/")
                if (name.contains(query, true)) matches += childPath
                if (child.isDirectory && visited < 20_000) queue.add(child to childPath)
            }
        }
        return Output(matches.joinToString("\n").ifBlank { "لا توجد نتائج" }, "find")
    }

    private fun grep(pattern: String, path: String): Output {
        if (pattern.isBlank() || path.isBlank()) return Output("استخدم: grep <text> <file>", "grep", 2)
        val resolvedResult = runCatching { resolve(path) }
        val resolved = resolvedResult.getOrNull() ?: return Output(
            resolvedResult.exceptionOrNull()?.message ?: "مسار غير صالح", "grep", 2
        )
        val file = findDocument(resolved.segments) ?: return Output("الملف غير موجود", "grep", 1)
        if (!file.isFile || file.length() > 1024 * 1024) return Output("grep يقبل ملفًا نصيًا حتى 1 MB فقط", "grep", 2)
        val matches = ArrayList<String>()
        return runCatching {
            resolver.openInputStream(file.uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).useLines { lines ->
                    lines.forEachIndexed { index, text ->
                        if (text.contains(pattern, true) && matches.size < 500) matches += "${index + 1}: $text"
                    }
                }
            } ?: error("تعذر فتح الملف")
            Output(matches.joinToString("\n").ifBlank { "لا توجد مطابقات" }, "grep")
        }.getOrElse { Output("تعذر البحث: ${it.message}", "grep", 1) }
    }

    private fun resolve(path: String): TerminalPathGuard.Resolved =
        if (path == "/") TerminalPathGuard.Resolved(emptyList(), "/") else paths.resolve(current, path)

    private fun findDocument(segments: List<String>): DocumentFile? {
        var document = root
        for (segment in segments) document = document.findFile(segment) ?: return null
        return document
    }
}
