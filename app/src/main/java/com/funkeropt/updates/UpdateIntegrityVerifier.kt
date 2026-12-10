package com.funkeropt.updates

import java.io.InputStream
import java.security.MessageDigest

/** Verifies a downloaded update against a publisher-provided SHA-256 before installation is offered. */
object UpdateIntegrityVerifier {
    fun sha256(input: InputStream, maxBytes: Long = 512L * 1024 * 1024): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        input.use { stream ->
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                total += count
                require(total <= maxBytes) { "ملف التحديث أكبر من الحد المسموح" }
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verify(actualSha256: String, expectedSha256: String?): Boolean {
        if (expectedSha256.isNullOrBlank()) return false
        val normalized = expectedSha256.removePrefix("sha256:").trim().lowercase()
        return normalized.matches(Regex("[0-9a-f]{64}")) && actualSha256.equals(normalized, true)
    }
}
