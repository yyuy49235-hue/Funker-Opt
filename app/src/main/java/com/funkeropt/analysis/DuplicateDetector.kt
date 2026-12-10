package com.funkeropt.analysis

import android.content.ContentResolver
import android.net.Uri
import com.funkeropt.core.DuplicateGroup
import com.funkeropt.core.ModEntry
import java.security.MessageDigest

/** Hashes only same-sized candidates, streaming in small buffers to bound memory. */
class DuplicateDetector(
    private val resolver: ContentResolver,
    private val maxFiles: Int = 20_000,
    private val maxTotalBytes: Long = 512L * 1024 * 1024
) {
    data class Result(val groups: List<DuplicateGroup>, val skippedFiles: Int, val bytesHashed: Long)

    fun find(files: List<ModEntry>): Result {
        val candidates = files.asSequence()
            .filter { !it.isDirectory && it.sizeBytes > 0 }
            .groupBy { it.sizeBytes }
            .values.filter { it.size > 1 }
            .flatten().take(maxFiles)
        val groups = LinkedHashMap<String, MutableList<String>>()
        var totalBytes = 0L
        var hashed = 0
        var skipped = 0
        val buffer = ByteArray(32 * 1024)

        for (entry in candidates) {
            if (totalBytes + entry.sizeBytes > maxTotalBytes) {
                skipped++
                continue
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var count = 0L
            try {
                resolver.openInputStream(entry.uri)?.use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        digest.update(buffer, 0, read)
                        count += read
                    }
                } ?: throw IllegalStateException("null stream")
                totalBytes += count
                if (count == entry.sizeBytes) {
                    val hash = digest.digest().joinToString("") { "%02x".format(it) }
                    groups.getOrPut("$count:$hash") { mutableListOf() }.add(entry.relativePath)
                    hashed++
                } else skipped++
            } catch (_: Exception) {
                skipped++
            }
        }
        val duplicates = groups.filterValues { it.size > 1 }.map { (key, paths) ->
            val size = key.substringBefore(':').toLongOrNull() ?: 0L
            val hash = key.substringAfter(':')
            DuplicateGroup(hash, size, paths.toList())
        }.sortedByDescending { it.sizeBytes }
        return Result(duplicates, skipped, totalBytes)
    }
}
