package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.ActivityRequest
import com.chaners.guiyuan.performance.OwnedWorkPath
import com.chaners.guiyuan.performance.SlowPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PerformanceOwnedWorkTest {
    @After
    fun reset() = PerformanceActivityCounters.retire()

    @Test
    fun selectedWorkUsesSameLeaseAndRetainsSlowCallWithoutChangingReturn() {
        var now = 1_000_000_000L
        var reads = 0
        val clock = object : PerformanceProbeClock {
            override val bootTime = true
            override fun nowNs(): Long { reads++; return now }
            override fun linuxTid() = 42
        }
        val token = "123e4567-e89b-42d3-a456-426614174000"
        PerformanceActivityCounters.begin(ActivityRequest(token, 1_000L, 31_000L), 1_000L, clock)
        val result = Any()
        assertSame(result, PerformanceActivityCounters.measureOwnedWork(OwnedWorkPath.VISUAL_CONFIG) {
            now += 6_000_000L
            result
        })
        PerformanceActivityCounters.measureOwnedWork(OwnedWorkPath.FEATURE_CONFIG) { now += 500_000L }
        val summary = requireNotNull(PerformanceActivityCounters.finish(token, 31_000L))
        val timing = requireNotNull(summary.ownedWorkTiming)
        assertEquals(listOf(1L, 1L, 0L, 0L), timing.paths.map { it.samples })
        assertEquals(listOf(6_000_000L, 500_000L, 0L, 0L), timing.paths.map { it.totalNs })
        assertEquals(SlowPath.VISUAL_CONFIG, summary.slowPaths?.events?.single()?.path)
        assertEquals(42, summary.slowPaths?.events?.single()?.linuxTid)
        val endedReads = reads
        assertSame(result, PerformanceActivityCounters.measureOwnedWork(OwnedWorkPath.FONT_REFRESH) { result })
        assertEquals(endedReads, reads)
    }
}
