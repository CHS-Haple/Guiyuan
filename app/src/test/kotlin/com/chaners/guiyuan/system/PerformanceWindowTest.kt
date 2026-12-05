package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivitySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceWindowTest {
    private fun cpu(start: Long?, end: Long?) =
        CpuMeasurement(20, 10L, 60_000L, 30L, 0.1, 1L, 1.0, 1L, 1L, 1, 1, start, end)

    private fun activity(start: Long, end: Long) =
        ActivitySummary("test", start, end, 0L, 0L, 0L, 0L)

    @Test
    fun reportsIntersectionWithoutEquatingWindows() {
        assertEquals(58_000L, measuredWindowOverlap(cpu(2_000L, 62_000L), activity(0L, 60_000L)))
        assertEquals(0L, measuredWindowOverlap(cpu(2_000L, 62_000L), activity(62_000L, 122_000L)))
        assertEquals(60_000L, measuredWindowOverlap(cpu(2_000L, 62_000L), activity(1_000L, 63_000L)))
    }

    @Test
    fun absentOrInvalidWindowIsNotZero() {
        assertNull(measuredWindowOverlap(cpu(null, null), activity(0L, 60_000L)))
        assertNull(measuredWindowOverlap(cpu(2_000L, 1_000L), activity(0L, 60_000L)))
        assertNull(measuredWindowOverlap(cpu(2_000L, 62_000L), null))
        assertNull(measuredWindowOverlap(cpu(2_000L, 62_000L), activity(10L, 0L)))
    }
}
