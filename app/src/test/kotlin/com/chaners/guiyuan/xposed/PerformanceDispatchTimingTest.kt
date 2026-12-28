package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.ActivityRequest
import com.chaners.guiyuan.performance.DispatchPath
import com.chaners.guiyuan.performance.DispatchTimingEvidence
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PerformanceDispatchTimingTest {
    private var now = 1_000_000_000L
    private val clock = object : PerformanceProbeClock {
        override val bootTime = true
        override fun nowNs() = now
        override fun linuxTid() = 42
    }
    private val token = "123e4567-e89b-42d3-a456-426614174000"
    private fun begin() = PerfActivityCounters.begin(ActivityRequest(token, 1_000L, 31_000L), 1_000L, clock)
    @After fun reset() = PerfActivityCounters.retire()

    @Test
    fun disabledIsIdentityAndActiveSeparatesQueueFromExecution() {
        val task = Runnable { now += 6_000_000L }
        assertSame(task, PerfOwnedWorkCounters.wrapDispatch(DispatchPath.FEATURE, task))
        begin()
        val wrapped = PerfOwnedWorkCounters.wrapDispatch(DispatchPath.FEATURE, task)
        now += 12_000_000L
        wrapped.run()
        val evidence = requireNotNull(PerfActivityCounters.finish(token, 31_000L)?.dispatchTiming)
        assertEquals(listOf(1L, 1L, 0L, 0L, 0L, 0L), evidence.paths.map { it.samples })
        assertEquals(12_000_000L, evidence.paths[0].totalNs)
        assertEquals(6_000_000L, evidence.paths[1].totalNs)
        assertEquals(evidence, DispatchTimingEvidence.decode(evidence.encode()))
        assertNull(DispatchTimingEvidence.decode(evidence.encode() + ",0"))
    }

    @Test
    fun retiredAndExpiredTasksStillRunWithoutAdmission() {
        begin()
        var runs = 0
        val task = PerfOwnedWorkCounters.wrapDispatch(DispatchPath.FONT, Runnable { runs++ })
        PerfActivityCounters.retire()
        val next = "123e4567-e89b-42d3-a456-426614174001"
        PerfActivityCounters.begin(ActivityRequest(next, 1_000L, 31_000L), 1_000L, clock)
        task.run()
        val late = PerfOwnedWorkCounters.wrapDispatch(DispatchPath.VISUAL, Runnable { runs++ })
        now = 34_000_000_000L
        late.run()
        PerfRenderCounters.measureModel { runs++ }
        // Synthetic completion exercises the counters; production rejects late completion.
        val summary = requireNotNull(PerfActivityCounters.finish(next, 31_000L))
        assertEquals(3, runs)
        assertEquals(0L, summary.modelEvaluations)
        assertEquals(List(6) { 0L }, summary.dispatchTiming?.paths?.map { it.samples })
    }
}
