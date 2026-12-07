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
    fun intervalBoundariesAreExclusiveAndSessionSnapshotIsFrozen() {
        val accumulator = PerformancePathTimingAccumulator()
        listOf(0L, 999_999L, 1_000_000L, 3_999_999L, 4_000_000L, 7_999_999L, 8_000_000L)
            .forEach(accumulator::record)
        val timing = requireNotNull(accumulator.finish())
        assertEquals(listOf(2L, 2L, 2L, 1L), timing.verifiedBands())
        accumulator.record(9_000_000L)
        assertEquals(timing, accumulator.finish())
        assertEquals(listOf(0L, 0L, 0L, 0L), PerformancePathTimingAccumulator().finish()?.verifiedBands())
    }

    @Test
    fun overflowCannotBecomeAValidMeasurement() {
        val accumulator = PerformancePathTimingAccumulator()
        accumulator.record(Long.MAX_VALUE)
        accumulator.record(1L)
        assertNull(accumulator.finish())
    }
}
