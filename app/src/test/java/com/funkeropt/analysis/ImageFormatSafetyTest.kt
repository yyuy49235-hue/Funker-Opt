package com.funkeropt.analysis

import com.funkeropt.core.ImageInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageFormatSafetyTest {
    private fun image(alpha: Boolean?, animated: Boolean = false) = ImageInfo(512, 512, "image/png", alpha, 512L * 512 * 4, animated)

    @Test fun animatedImageRequiresManualReview() {
        assertEquals(ImageFormatSafety.Recommendation.MANUAL_REVIEW,
            ImageFormatSafety.choose("animation.gif", image(true, true), true).recommendation)
    }

    @Test fun transparentImageUsesAlphaSafeFormat() {
        assertEquals(ImageFormatSafety.Recommendation.PNG,
            ImageFormatSafety.choose("sprite.png", image(true), true).recommendation)
    }

    @Test fun opaqueImageKeepsOriginalWhenLossyDisabled() {
        assertEquals(ImageFormatSafety.Recommendation.KEEP_ORIGINAL,
            ImageFormatSafety.choose("sprite.bmp", image(false), false).recommendation)
    }
}
