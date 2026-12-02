package com.chaners.guiyuan.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    fun signedOffsetCommitsOnlyCompleteInRangeIntegers() {
        val range = -10..10
        assertEquals(-10, integerInputValue("-10", range))
        assertEquals(10, integerInputValue("10", range))
        assertEquals(0, integerInputValue("0", range))
        for (invalid in listOf("", "-", "--1", "1-2", "-11", "11", "1.5", "abc")) {
            assertNull(integerInputValue(invalid, range))
        }
        assertEquals(-7, NumericSliderUnit.INTEGER.display(-7f))
        assertEquals(-7f, NumericSliderUnit.INTEGER.raw(-7), 0.0001f)
    }

    @Test
    fun percentRejectsInvalidValuesInsteadOfClamping() {
        val range = 60..100
        assertEquals(60, integerInputValue("60", range))
        assertEquals(73, integerInputValue("73", range))
        assertEquals(100, integerInputValue("100", range))
        for (invalid in listOf("", "06", "59", "101", "-1", "71%", "999999999999999999")) {
            assertNull(integerInputValue(invalid, range))
        }
        assertEquals(0, integerInputValue("0", 0..100))
    }
}
