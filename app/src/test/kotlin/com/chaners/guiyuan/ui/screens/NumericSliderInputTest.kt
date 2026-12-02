package com.chaners.guiyuan.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NumericSliderInputTest {
    @Test
    fun percentRatioRoundTripsInDisplayedUnits() {
        val unit = NumericSliderUnit.RATIO
        for (percent in 40..160) {
            assertEquals(percent, unit.display(unit.raw(percent)))
        }
        assertEquals(0.71f, unit.raw(71), 0.0001f)
        assertEquals(71, NumericSliderUnit.PERCENT.display(71f))
        assertEquals(71f, NumericSliderUnit.PERCENT.raw(71), 0.0001f)
    }

    @Test
    fun signedOffsetAllowsIntermediateMinusAndBothEndpoints() {
        val range = -10..10
        assertTrue(integerInputAccepts("", range))
        assertTrue(integerInputAccepts("-", range))
        assertTrue(integerInputAccepts("-10", range))
        assertTrue(integerInputAccepts("10", range))
        assertFalse(integerInputAccepts("--1", range))
        assertFalse(integerInputAccepts("1-2", range))
        assertFalse(integerInputAccepts("-100", range))
        assertFalse(integerInputAccepts("1.5", range))
        assertEquals(-7, NumericSliderUnit.INTEGER.display(-7f))
        assertEquals(-7f, NumericSliderUnit.INTEGER.raw(-7), 0.0001f)
    }

    @Test
    fun unsignedPercentKeepsExistingInputContract() {
        val range = 0..100
        assertTrue(integerInputAccepts("", range))
        assertTrue(integerInputAccepts("0", range))
        assertTrue(integerInputAccepts("100", range))
        assertFalse(integerInputAccepts("-1", range))
        assertFalse(integerInputAccepts("1000", range))
        assertFalse(integerInputAccepts("71%", range))
    }
}
