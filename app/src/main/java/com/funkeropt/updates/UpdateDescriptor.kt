package com.funkeropt.updates

/** Data contract for a manually approved app/tool/library update. No silent installation. */
data class UpdateDescriptor(
    val componentId: String,
    val displayName: String,
    val currentVersion: String,
    val availableVersion: String,
    val releaseNotes: String,
    val downloadUri: String?,
    val sha256: String?,
    val publishedAtEpochMs: Long?
) {
    fun isNewer(): Boolean = compareVersions(availableVersion, currentVersion) > 0

    private fun compareVersions(left: String, right: String): Int {
        val a = left.split('.', '-', '+')
        val b = right.split('.', '-', '+')
        for (index in 0 until maxOf(a.size, b.size)) {
            val av = a.getOrNull(index)?.toLongOrNull() ?: 0L
            val bv = b.getOrNull(index)?.toLongOrNull() ?: 0L
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }
}

enum class UpdateState { AVAILABLE, DOWNLOADED, VERIFIED, AWAITING_USER, INSTALLED, ROLLED_BACK, FAILED }
