package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.settings.FontWeightMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeFontInputEvidenceTest {
    @Test
    fun defaultAndSupportedRadioLabelsShareAStableProbeAlphabet() {
        val expected = "2345GAEHLT+"
        assertEquals(expected, NativeFontInputEvidence.mobileCoverage(""))
        assertEquals(expected, NativeFontInputEvidence.mobileCoverage("5G"))
        assertEquals(expected, NativeFontInputEvidence.mobileCoverage("-_"))
    }

    @Test
    fun newGlyphsAreIncludedOnceAndLongLabelsAreRejected() {
        val alphabet = NativeFontInputEvidence.mobileCoverage("6X6")!!
        assertEquals(1, alphabet.count { it == '6' })
        assertEquals(1, alphabet.count { it == 'X' })
        assertTrue(alphabet.contains("2345"))
        assertNull(NativeFontInputEvidence.mobileCoverage("X".repeat(25)))
    }

    @Test
    fun absentFontSourceCannotProvideAWeightAxis() {
        assertNull(NativeFontInputEvidence.fileAxis(null, FontWeightMode.AUTO))
        assertNull(NativeFontInputEvidence.fileAxis("", FontWeightMode.TYPEFACE))
    }
}
