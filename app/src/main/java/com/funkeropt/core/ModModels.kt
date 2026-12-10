package com.funkeropt.core

import android.net.Uri
import java.util.Locale

/** Stable identifiers used by reports, history, and the learning store. */
data class ModIdentity(
    val displayName: String,
    val treeUri: Uri,
    val normalizedName: String = displayName.trim().lowercase(Locale.ROOT)
)

enum class AssetKind {
    IMAGE, ATLAS_XML, JSON, LUA, AUDIO, VIDEO, TEXT, ARCHIVE, UNKNOWN
}

data class ModEntry(
    val relativePath: String,
    val name: String,
    val extension: String,
    val kind: AssetKind,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedEpochMs: Long,
    val uri: Uri
)

data class ImageInfo(
    val width: Int,
    val height: Int,
    val mimeType: String?,
    val alpha: Boolean?,
    val estimatedDecodedBytes: Long,
    val isAnimatedCandidate: Boolean = false
) {
    val pixelCount: Long get() = width.toLong() * height.toLong()
    val longestSide: Int get() = maxOf(width, height)
    val aspectRatio: Double get() = if (height == 0) 0.0 else width.toDouble() / height
}

data class AtlasFrame(
    val name: String,
    val x: Double?,
    val y: Double?,
    val width: Double?,
    val height: Double?,
    val frameX: Double?,
    val frameY: Double?,
    val frameWidth: Double?,
    val frameHeight: Double?,
    val rotated: Boolean?
)

data class AtlasInfo(
    val relativePath: String,
    val frames: List<AtlasFrame>,
    val malformedFrames: Int,
    val duplicateFrameNames: List<String>,
    val boundsWarnings: List<String>
)

data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val paths: List<String>
)

data class ReferenceFinding(
    val targetPath: String,
    val referencedBy: List<String>,
    val confidence: Confidence
)

enum class Confidence { HIGH, MEDIUM, LOW }

data class AnalysisWarning(
    val code: String,
    val path: String?,
    val message: String,
    val severity: Severity = Severity.INFO
)

enum class Severity { INFO, WARNING, ERROR }

data class ModAnalysisReport(
    val identity: ModIdentity,
    val startedAtEpochMs: Long,
    val completedAtEpochMs: Long,
    val entries: List<ModEntry>,
    val images: Map<String, ImageInfo>,
    val atlases: Map<String, AtlasInfo>,
    val duplicates: List<DuplicateGroup>,
    val references: List<ReferenceFinding>,
    val warnings: List<AnalysisWarning>,
    val truncated: Boolean,
    val bytesInspected: Long,
    val filesInspected: Int
) {
    val durationMs: Long get() = (completedAtEpochMs - startedAtEpochMs).coerceAtLeast(0)
    val files: List<ModEntry> get() = entries.filterNot { it.isDirectory }
    val directories: List<ModEntry> get() = entries.filter { it.isDirectory }
    fun count(kind: AssetKind): Int = files.count { it.kind == kind }
}

data class ScanLimits(
    val maxEntries: Int = 100_000,
    val maxDepth: Int = 64,
    val maxFileBytesForTextAnalysis: Long = 4L * 1024 * 1024,
    val maxTotalBytesForHashing: Long = 512L * 1024 * 1024,
    val maxHashes: Int = 20_000,
    val maxReferencesPerFile: Int = 20_000
) {
    init {
        require(maxEntries > 0)
        require(maxDepth > 0)
        require(maxFileBytesForTextAnalysis > 0)
        require(maxTotalBytesForHashing > 0)
        require(maxHashes > 0)
        require(maxReferencesPerFile > 0)
    }
}

object AssetKinds {
    private val images = setOf("png", "jpg", "jpeg", "webp", "bmp", "gif")
    private val audio = setOf("ogg", "mp3", "wav", "flac", "m4a")
    private val video = setOf("mp4", "webm", "mkv", "mov")
    private val archives = setOf("zip", "7z", "rar")
    private val text = setOf("txt", "md", "ini", "cfg", "csv", "hscript")

    fun fromName(name: String): AssetKind {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            ext in images -> AssetKind.IMAGE
            ext == "xml" -> AssetKind.ATLAS_XML
            ext == "json" -> AssetKind.JSON
            ext == "lua" -> AssetKind.LUA
            ext in audio -> AssetKind.AUDIO
            ext in video -> AssetKind.VIDEO
            ext in archives -> AssetKind.ARCHIVE
            ext in text -> AssetKind.TEXT
            else -> AssetKind.UNKNOWN
        }
    }

    fun normalizedPath(path: String): String = path
        .replace('\\', '/')
        .split('/')
        .filter { it.isNotBlank() && it != "." }
        .joinToString("/")
        .lowercase(Locale.ROOT)

    fun baseName(path: String): String = path.substringAfterLast('/').substringBeforeLast('.', path.substringAfterLast('/'))
}
