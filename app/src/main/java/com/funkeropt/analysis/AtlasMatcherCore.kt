package com.funkeropt.analysis

import java.util.Locale

/** Pure path-matching logic, separated from Android document handles for deterministic tests. */
class AtlasMatcherCore {
    data class AssetPath(val relativePath: String, val name: String, val extension: String)
    data class Match(val xmlPath: String, val imagePath: String, val confidence: Confidence)
    enum class Confidence { EXACT_SIBLING, UNIQUE_BASENAME, AMBIGUOUS, MISSING }
    data class Result(val matches: List<Match>, val ambiguousXml: List<String>, val missingXml: List<String>)

    private val imageExtensions = listOf("png", "jpg", "jpeg", "webp", "bmp")

    fun match(files: List<AssetPath>): Result {
        val images = files.filter { it.extension.lowercase(Locale.ROOT) in imageExtensions }
        val xmlFiles = files.filter { it.extension.equals("xml", true) }
        val byDirectoryAndBase = images.groupBy { key(directory(it.relativePath), base(it.name)) }
        val byBase = images.groupBy { base(it.name) }
        val matches = ArrayList<Match>()
        val ambiguous = ArrayList<String>()
        val missing = ArrayList<String>()

        for (xml in xmlFiles) {
            val base = base(xml.name)
            val siblingCandidates = byDirectoryAndBase[key(directory(xml.relativePath), base)].orEmpty()
            if (siblingCandidates.size == 1) {
                matches += Match(xml.relativePath, siblingCandidates.single().relativePath, Confidence.EXACT_SIBLING)
                continue
            }
            if (siblingCandidates.size > 1) {
                ambiguous += xml.relativePath
                continue
            }
            val globalCandidates = byBase[base].orEmpty()
            when {
                globalCandidates.size == 1 -> matches += Match(xml.relativePath, globalCandidates.single().relativePath, Confidence.UNIQUE_BASENAME)
                globalCandidates.size > 1 -> ambiguous += xml.relativePath
                else -> missing += xml.relativePath
            }
        }
        return Result(matches, ambiguous, missing)
    }

    private fun directory(path: String): String = path.substringBeforeLast('/', "").lowercase(Locale.ROOT)
    private fun base(name: String): String = name.substringBeforeLast('.', name).lowercase(Locale.ROOT)
    private fun key(directory: String, base: String): String = "$directory/$base"
}
