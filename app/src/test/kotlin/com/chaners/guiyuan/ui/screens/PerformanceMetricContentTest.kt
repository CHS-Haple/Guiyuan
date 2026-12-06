package com.chaners.guiyuan.ui.screens

import com.chaners.guiyuan.performance.ActivityPathTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceMetricContentTest {
    @Test
    fun measuredZeroAndAbsentTimingRemainDistinct() {
        assertNull(measuredTimingTotal(ActivityPathTiming(0L, 0L, 0L)))
        assertEquals(0.0, requireNotNull(measuredTimingTotal(ActivityPathTiming(1L, 0L, 0L))), 0.0)
        assertEquals(4270.0, requireNotNull(measuredTimingTotal(ActivityPathTiming(1L, 4270L, 4270L))), 0.0)
        assertNull(measuredTimingTotal(ActivityPathTiming(1L, 1L, 0L)))
    }
}
