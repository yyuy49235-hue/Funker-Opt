package com.funkeropt.analysis

import android.content.ContentResolver
import com.funkeropt.core.Confidence
import com.funkeropt.core.ModEntry
import com.funkeropt.core.ReferenceFinding
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale

/**
 * Bounded heuristic cross-reference scan. It tokenizes text once and uses indexed aliases,
 * avoiding a full asset-list search for every line. Findings are never deletion authorization.
 */
class TextReferenceAnalyzer(
    private val resolver: ContentResolver,
    private val maxTextBytes: Long = 4L * 1024 * 1024,
    private val maxReferencesPerFile: Int = 20_000,
    private val maxTotalTextBytes: Long = 64L * 1024 * 1024
) {
    data class Result(
        val findings: List<ReferenceFinding>,
        val unreadable: Int,
        val scannedTextFiles: Int,
        val bytesRead: Long,
        val budgetExhausted: Boolean
    )

    private val tokenPattern = Regex("[A-Za-z0-9_./-]{4,}")

    fun analyze(entries: List<ModEntry>): Result {
        val files = entries.filterNot { it.isDirectory }
        val assets = files.filter {
            it.extension.lowercase(Locale.ROOT) in setOf("png", "jpg", "jpeg", "webp", "xml", "ogg", "mp3", "wav")
        }
        val searchable = files.filter {
            it.extension.lowercase(Locale.ROOT) in setOf("lua", "json", "xml", "txt", "ini", "hscript") &&
                it.sizeBytes in 1..maxTextBytes
        }
        val aliases = buildAliasIndex(assets)
        val refs = HashMap<String, MutableSet<String>>()
        var unreadable = 0
        var scanned = 0
        var totalBytesRead = 0L
        var budgetExhausted = false

        for (source in searchable) {
            if (totalBytesRead >= maxTotalTextBytes) {
                budgetExhausted = true
                break
            }
            try {
                resolver.openInputStream(source.uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8), 16 * 1024).use { reader ->
                        var found = 0
                        while (found < maxReferencesPerFile) {
                            val line = reader.readLine() ?: break
                            val lineBytes = line.toByteArray(Charsets.UTF_8).size.toLong()
                            if (totalBytesRead + lineBytes > maxTotalTextBytes) {
                                budgetExhausted = true
                                break
                            }
                            totalBytesRead += lineBytes
                            for (match in tokenPattern.findAll(line)) {
                                val token = normalizeToken(match.value)
                                if (token.length < 4) continue
                                val targets = aliases[token] ?: continue
                                for (target in targets) {
                                    refs.getOrPut(target) { linkedSetOf() }.add(source.relativePath)
                                }
                                found += targets.size
                                if (found >= maxReferencesPerFile) break
                            }
                        }
                    }
                } ?: throw IllegalStateException("null stream")
                scanned++
            } catch (_: Exception) {
                unreadable++
            }
            if (budgetExhausted) break
        }

        val findings = assets.mapNotNull { asset ->
            val key = normalizePath(asset.relativePath)
            val sources = refs[key]?.toList().orEmpty()
            if (sources.isEmpty()) null else ReferenceFinding(
                targetPath = asset.relativePath,
                referencedBy = sources,
                confidence = when {
                    sources.any { it.endsWith(".lua", true) } -> Confidence.MEDIUM
                    sources.isNotEmpty() -> Confidence.LOW
                    else -> Confidence.LOW
                }
            )
        }
        return Result(findings, unreadable, scanned, totalBytesRead, budgetExhausted)
    }

    private fun buildAliasIndex(assets: List<ModEntry>): Map<String, Set<String>> {
        val mutable = HashMap<String, MutableSet<String>>()
        for (asset in assets) {
            val path = normalizePath(asset.relativePath)
            val noExtension = path.substringBeforeLast('.', path)
            val base = noExtension.substringAfterLast('/')
            mutable.getOrPut(path) { linkedSetOf() }.add(path)
            mutable.getOrPut(noExtension) { linkedSetOf() }.add(path)
            if (base.length >= 4) mutable.getOrPut(base) { linkedSetOf() }.add(path)
        }
        return mutable
    }

    private fun normalizeToken(value: String): String {
        var token = value.trim().trim('"', '\'', '`', '(', ')', '[', ']', '{', '}', ',', ';', ':')
            .replace('\\', '/')
            .removePrefix("./")
            .lowercase(Locale.ROOT)
        token = token.substringAfter("/mods/", token)
        return token
    }

    private fun normalizePath(path: String): String = path
        .replace('\\', '/')
        .trim('/')
        .lowercase(Locale.ROOT)
}
