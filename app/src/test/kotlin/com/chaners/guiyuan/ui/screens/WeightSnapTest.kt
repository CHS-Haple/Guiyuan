package com.chaners.guiyuan.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import com.chaners.guiyuan.settings.FontWeightAxis
import com.chaners.guiyuan.settings.NativeFontAxis
import org.junit.Test

class WeightSnapTest {
    @Test
    fun verifiedAxisRoundsInwardAndDoesNotInventUnavailableBounds() {
        val fractional = NativeFontAxis.State.Variable(FontWeightAxis(251.2f, 400f, 749.8f))
        assertEquals(252..749, fractional.adjustableSupport()?.range)
        assertNull(NativeFontAxis.State.Pending.adjustableSupport()?.range)
        assertNull(NativeFontAxis.State.Unavailable.adjustableSupport()?.range)

        // The native axis can exist but have no full integer range usable by the slider.
        val tooNarrow = NativeFontAxis.State.Variable(FontWeightAxis(400.2f, 400.5f, 400.8f))
        assertNull(tooNarrow.adjustableSupport()?.range)
    }

    @Test
    fun discreteReportRetainsBothVerifiedChoices() {
        val state = NativeFontAxis.State.Discrete(listOf(400, 700))
        assertEquals(400..700, state.adjustableSupport()?.range)
        assertNull(NativeFontAxis.State.Discrete(listOf(400)).adjustableSupport()?.range)
        assertEquals(100..1000, NativeFontAxis.State.Requested.adjustableSupport()?.range)
    }

    @Test
    fun buildsAnchorsOnlyInsideVerifiedFontAxis() {
        assertEquals((150..700 step 50).map(Int::toFloat), weightSnapPoints(150..700))
        assertEquals((400..600 step 50).map(Int::toFloat), weightSnapPoints(375..625))
        assertEquals(listOf(650f, 700f), weightSnapPoints(630..710))
        assertEquals((200..1000 step 50).map(Int::toFloat), weightSnapPoints(200..1000))
        assertEquals(emptyList<Float>(), weightSnapPoints(301..349))
    }

    @Test
    fun magnetThresholdStaysWithinNativeContinuousSliderLimits() {
        assertEquals(0.02f, weightSnapThreshold(150..700), 0.00001f)
        assertTrue(weightSnapThreshold(200..1000) < 0.02f)
        assertTrue(weightSnapThreshold(200..1000) * 800f <= 12.5f)
        assertEquals(0.02f, weightSnapThreshold(630..710), 0.00001f)
    }
}
