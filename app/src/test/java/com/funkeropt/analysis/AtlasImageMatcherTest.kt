package com.funkeropt.analysis

import org.junit.Assert.assertEquals
import org.junit.Test

class AtlasImageMatcherTest {
    private fun asset(path: String) = AtlasMatcherCore.AssetPath(
        relativePath = path,
        name = path.substringAfterLast('/'),
        extension = path.substringAfterLast('.', "")
    )

    @Test fun matchesSiblingImageByBasename() {
        val result = AtlasMatcherCore().match(listOf(asset("images/NOTE_assets.xml"), asset("images/NOTE_assets.png")))
        assertEquals("images/NOTE_assets.png", result.matches.single().imagePath)
        assertEquals(AtlasMatcherCore.Confidence.EXACT_SIBLING, result.matches.single().confidence)
    }

    @Test fun doesNotGuessWhenSiblingImagesAreAmbiguous() {
        val result = AtlasMatcherCore().match(listOf(asset("images/atlas.xml"), asset("images/atlas.png"), asset("images/atlas.webp")))
        assertEquals(listOf("images/atlas.xml"), result.ambiguousXml)
        assertEquals(0, result.matches.size)
    }

    @Test fun uniqueBasenameMayMatchAcrossDirectories() {
        val result = AtlasMatcherCore().match(listOf(asset("stages/void.xml"), asset("images/void.png")))
        assertEquals(AtlasMatcherCore.Confidence.UNIQUE_BASENAME, result.matches.single().confidence)
    }
}
