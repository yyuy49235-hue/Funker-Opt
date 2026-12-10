package com.funkeropt.analysis

import com.funkeropt.core.ModEntry

/** Resolves atlas XML to image assets conservatively; never guesses between multiple candidates. */
class AtlasImageMatcher(private val core: AtlasMatcherCore = AtlasMatcherCore()) {
    data class Match(val xmlPath: String, val imagePath: String, val confidence: AtlasMatcherCore.Confidence)
    data class Result(val matches: List<Match>, val ambiguousXml: List<String>, val missingXml: List<String>)

    fun match(files: List<ModEntry>): Result {
        val paths = files.asSequence().filterNot { it.isDirectory }.map {
            AtlasMatcherCore.AssetPath(it.relativePath, it.name, it.extension)
        }.toList()
        val result = core.match(paths)
        return Result(
            result.matches.map { Match(it.xmlPath, it.imagePath, it.confidence) },
            result.ambiguousXml,
            result.missingXml
        )
    }
}
