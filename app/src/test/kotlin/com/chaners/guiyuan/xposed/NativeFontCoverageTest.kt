package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.settings.FontWeightMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Font coverage must be bounded to native mobile-label glyphs. */
class NativeFontCoverageTest {
    @Test
    fun familiarMobileLabelsUseTheBoundedNativeCoverageSet() {
        val expected = "2345GAEHLT+"
        for (label in listOf("", "5G", "4G+", "LTE", "H+", "3G-A")) {
            assertEquals(expected, NativeFontInputEvidence.mobileCoverage(label))
        }
    }

    @Test
    fun novelMobileLabelsAddGlyphsWithoutIncludingSeparators() {
        val coverage = requireNotNull(NativeFontInputEvidence.mobileCoverage("NR_5G-测试"))
        for (glyph in "NR测试") assertTrue(glyph in coverage)
        assertFalse('-' in coverage)
        assertFalse('_' in coverage)
        assertEquals(coverage.toSortedSet().joinToString(""), coverage)
    }

    @Test
    fun unboundedMobileLabelCannotTriggerAnUnboundedFontProbe() {
        assertNull(NativeFontInputEvidence.mobileCoverage("5".repeat(25)))
        assertTrue(NativeFontInputEvidence.mobileCoverage("5".repeat(24)) != null)
    }
    @Test
    fun missingFontSourceDoesNotBorrowAnAxisHint() {
        assertNull(NativeFontInputEvidence.fileAxis(null, FontWeightMode.AUTO))
        assertNull(NativeFontInputEvidence.fileAxis("", FontWeightMode.TYPEFACE))
    }

}
