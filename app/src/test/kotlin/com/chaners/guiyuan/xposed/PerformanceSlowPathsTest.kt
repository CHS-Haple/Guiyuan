package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.ActivityRequest
import com.chaners.guiyuan.performance.SlowPath
import com.chaners.guiyuan.performance.SlowPathEvidence
import com.chaners.guiyuan.performance.ModelSurface
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceSlowPathsTest {
    @After
    fun reset() = PerformanceActivityCounters.retire()

    @Test
    fun boundedSelectionKeepsLongestAndCountsOmittedWithoutReadingEveryTid() {
        var reads = 0
        val collector = PerformanceSlowPaths(object : PerformanceProbeClock {
            override val bootTime = true
            override fun nowNs() = 1_000_000_000L
            override fun linuxTid(): Int { reads++; return 42 }
        })
        collector.record(SlowPath.DRAW, 1_001_000_000L, 3_999_999L)
        repeat(10) { i ->
            collector.record(SlowPath.MODEL, 1_010_000_000L + i * 1_000_000L, (i + 4) * 1_000_000L)
        }
        collector.record(SlowPath.DRAW, 1_030_000_000L, 4_000_000L)
        val evidence = requireNotNull(collector.finish(30_000L))
        assertEquals(11L, evidence.eligibleCount)
        assertEquals(8, evidence.events.size)
        assertEquals((6L..13L).map { it * 1_000_000L }, evidence.events.map { it.durationNs })
        assertEquals(10, reads)
        assertEquals(evidence, SlowPathEvidence.decode(evidence.encode(30_000L), 30_000L, 1_000L))
        collector.record(SlowPath.DRAW, 1_040_000_000L, 100_000_000L)
        assertEquals(evidence, collector.finish(30_000L))
    }

    @Test
    fun actualProbeWrappersPreservePathOutcomeAndDoNotReadClockWhenDisabled() {
        var now = 1_000_000_000L
        var reads = 0
        val clock = object : PerformanceProbeClock {
            override val bootTime = true
            override fun nowNs(): Long { reads++; return now }
            override fun linuxTid() = 42
        }
        val token = "123e4567-e89b-42d3-a456-426614174000"
        assertEquals(5, PerformanceActivityCounters.measureModel { 5 })
        PerformanceActivityCounters.begin(ActivityRequest(token, 1_000L, 31_000L), 1_000L, clock)
        PerformanceActivityCounters.measureModel { now += 5_000_000L }
        PerformanceActivityCounters.measureDraw { now += 6_000_000L }
        assertNull(PerformanceActivityCounters.observeStateReceipt<Any>(StateReceiptSource.WIFI) { now += 7_000_000L; null })
        val result = requireNotNull(PerformanceActivityCounters.finish(token, 31_000L))
        val events = requireNotNull(result.slowPaths).events
        assertEquals(listOf(SlowPath.MODEL, SlowPath.DRAW, SlowPath.WIFI_NOT_PUBLISHED), events.map { it.path })
        assertEquals(listOf(0L, 5_000_000L, 11_000_000L), events.map { it.startOffsetNs })
        assertEquals(listOf(42, 42, 42), events.map { it.linuxTid })
        assertNull(SlowPathEvidence.decode(result.slowPaths?.encode(30_000L), 30_000L, 5_000L))
        val endedReads = reads
        PerformanceActivityCounters.measureDraw { now += 9_000_000L }
        assertEquals(endedReads, reads)
    }

    @Test
    fun retainedSlowCallsIdentifyTheActualPresentationSurface() {
        var now = 1_000_000_000L
        val clock = object : PerformanceProbeClock {
            override val bootTime = true
            override fun nowNs() = now
            override fun linuxTid() = 42
        }
        val token = "123e4567-e89b-42d3-a456-426614174000"
        PerformanceActivityCounters.begin(ActivityRequest(token, 1_000L, 31_000L), 1_000L, clock)
        PerformanceActivityCounters.measureModel(ModelSurface.CONTROL_CENTER) { now += 5_000_000L }
        PerformanceActivityCounters.measureDraw(ModelSurface.AOD) { now += 6_000_000L }
        val slow = requireNotNull(PerformanceActivityCounters.finish(token, 31_000L)?.slowPaths)
        assertEquals(listOf(SlowPath.MODEL_CONTROL_CENTER, SlowPath.DRAW_AOD), slow.events.map { it.path })
        assertEquals(slow, SlowPathEvidence.decode(slow.encode(30_000L), 30_000L, 1_000L))
        assertEquals(0, SlowPath.MODEL.ordinal)
        assertEquals(1, SlowPath.DRAW.ordinal)
    }

    @Test
    fun retainedSlowCallCanOccurAfterOriginalLeaseWindow() {
        val collector = PerformanceSlowPaths(object : PerformanceProbeClock {
            override val bootTime = true
            override fun nowNs() = 1_000_000_000L
            override fun linuxTid() = 42
        })
        collector.record(SlowPath.DRAW, 121_000_000_000L, 8_000_000L)
        val evidence = requireNotNull(collector.finish(125_000L))
        assertEquals(120_000_000_000L, evidence.events.single().startOffsetNs)
        assertEquals(evidence, SlowPathEvidence.decode(evidence.encode(125_000L), 125_000L, 1_000L))
        assertNull(evidence.encode(100_000L))
        assertNull(evidence.encode(Long.MAX_VALUE))
    }
}
