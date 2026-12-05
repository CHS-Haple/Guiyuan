package com.chaners.guiyuan.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformancePathTimingAccumulatorTest {
    @Test
    fun tracksOnlyBoundedCompleteSamples() {
        val accumulator = PerformancePathTimingAccumulator()
        accumulator.record(80L)
        accumulator.record(40L)
        val timing = requireNotNull(accumulator.finish())
        accumulator.record(1000L)
        assertEquals(2L, timing.samples)
        assertEquals(120L, timing.totalNs)
        assertEquals(80L, timing.maxNs)
        assertEquals(timing, accumulator.finish())
    }

    @Test
    fun overflowCannotBecomeAValidMeasurement() {
        val accumulator = PerformancePathTimingAccumulator()
        accumulator.record(Long.MAX_VALUE)
        accumulator.record(1L)
        assertNull(accumulator.finish())
    }
}
