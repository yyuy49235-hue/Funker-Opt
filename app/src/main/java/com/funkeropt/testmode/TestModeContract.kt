package com.funkeropt.testmode

/** Test mode uses app-bundled fixtures only and has no handle to the selected real mod tree. */
class TestModeContract(private val unlocked: Boolean) {
    data class Fixture(val id: String, val fileName: String, val expectedWidth: Int, val expectedHeight: Int)
    data class TestResult(val id: String, val passed: Boolean, val details: String, val durationMs: Long)

    fun requireUnlocked() { check(unlocked) { "وضع الاختبار المتقدم مقفول" } }

    fun fixtures(): List<Fixture> {
        requireUnlocked()
        return listOf(
            Fixture("png-small", "fixture_small.png", 64, 64),
            Fixture("png-alpha", "fixture_alpha.png", 256, 128),
            Fixture("atlas-basic", "fixture_atlas.xml", 0, 0),
            Fixture("atlas-offset", "fixture_atlas_offset.xml", 0, 0),
            Fixture("invalid-xml", "fixture_invalid.xml", 0, 0)
        )
    }

    fun assertNoRealModAccess(realModTreeWasOpened: Boolean) {
        requireUnlocked()
        check(!realModTreeWasOpened) { "وضع الاختبار ممنوع من فتح مجلد مود حقيقي" }
    }
}
