package com.chaners.guiyuan.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SystemUiCpuSamplerTest {
    @Test
    fun calculatesSystemShareCoreEquivalentAndMemoryUsingActualWindow() {
        val first = timed(requireNotNull(parseCpuSnapshot(cpuSnapshotFixture())), 0)
        val second = timed(
            requireNotNull(parseCpuSnapshot(cpuSnapshotFixture(userTicks = 220L, totalTicks = 34000L, rssPages = 1100L))),
            30_100,
        )
        val sample = measured(first, second)
        assertEquals(1000L, sample.processCpuMs)
        assertEquals(30_100L, sample.elapsedMs)
        assertEquals(50L, sample.startElapsedMs)
        assertEquals(30_150L, sample.endElapsedMs)
        assertEquals(200L, sample.readUncertaintyMs)
        assertEquals(100.0 / 240.0, sample.cpuSharePercent, 0.0001)
        assertEquals(100_000.0 / 30_100.0, requireNotNull(sample.coreEquivalentPercent), 0.0001)
        assertEquals(4_194_304L, sample.rssBeforeBytes)
        assertEquals(4_505_600L, sample.rssAfterBytes)
    }

    @Test
    fun processGenerationChangeAndCounterRegressionAreRejected() {
        val first = timed(requireNotNull(parseCpuSnapshot(cpuSnapshotFixture())), 0)
        val replaced = timed(first.counters.copy(startTicks = 4001L, systemTicks = 34000L), 30_100)
        val reset = timed(first.counters.copy(processTicks = 149, systemTicks = 34000L), 30_100)
        assertEquals(CpuOutcome.Unavailable(CpuFailure.PROCESS_RESTARTED), calculate(first, replaced))
        assertEquals(CpuOutcome.Unavailable(CpuFailure.INVALID_COUNTERS), calculate(first, reset))
    }

    @Test
    fun missingClockOrPageSizeDoesNotInventValues() {
        val first = timed(requireNotNull(parseCpuSnapshot(cpuSnapshotFixture())), 0)
        val second = timed(first.counters.copy(processTicks = 160, systemTicks = 34000), 30_100)
        val sample = (calculateCpuMeasurement(first, second, PerformanceDuration.STANDARD, null, null) as CpuOutcome.Measured).value
        assertNull(sample.processCpuMs)
        assertNull(sample.coreEquivalentPercent)
        assertNull(sample.rssAfterBytes)
    }

    @Test
    fun rejectsSlowEndpointReadsSuspendAndLateCompletion() {
        val first = timed(requireNotNull(parseCpuSnapshot(cpuSnapshotFixture())), 0)
        val counters = first.counters.copy(processTicks = 160, systemTicks = 34000)
        val slow = timed(counters, 30_100).copy(afterMs = 32_000)
        val suspended = timed(counters, 30_100).copy(uptimeAfterMs = 29_000)
        val late = timed(counters, 34_000)
        val backwardsRead = timed(counters, 30_100).copy(afterMs = 30_000)
        for (second in listOf(slow, suspended, late, backwardsRead)) {
            assertEquals(CpuOutcome.Unavailable(CpuFailure.TIMING_UNCERTAIN), calculate(first, second))
        }
    }

    @Test
    fun unavailableOptionalMemoryOrThreadsDoNotInvalidateCpu() {
        val snapshot = requireNotNull(parseCpuSnapshot(cpuSnapshotFixture(rssPages = -1, threads = 0)))
        assertNull(snapshot.rssPages)
        assertNull(snapshot.threads)
        val first = timed(snapshot.copy(rssPages = Long.MAX_VALUE), 0)
        val second = timed(snapshot.copy(systemTicks = 34000), 30_100)
        assertNull(measured(first, second).rssBeforeBytes)
    }

    private fun calculate(first: TimedCpuSnapshot, second: TimedCpuSnapshot): CpuOutcome =
        calculateCpuMeasurement(first, second, PerformanceDuration.STANDARD, 100L, 4096L)

    private fun measured(first: TimedCpuSnapshot, second: TimedCpuSnapshot): CpuMeasurement =
        (calculate(first, second) as CpuOutcome.Measured).value

    private fun timed(counters: CpuSnapshot, start: Long): TimedCpuSnapshot =
        TimedCpuSnapshot(counters, start, start + 100, start, start + 100)

    @Test
    fun manualWindowsUseObservedDurationWithoutFixedPlanOrLateBound() {
        val first = timed(requireNotNull(parseCpuSnapshot(cpuSnapshotFixture())), 0)
        val counters = first.counters.copy(processTicks = 250L, systemTicks = 34000L)
        val second = timed(counters, 125_000L)
        val sample = (calculateCpuMeasurement(first, second, null, 100L, 4096L) as CpuOutcome.Measured).value
        assertEquals(125_000L, sample.elapsedMs)
        assertEquals(1000L, sample.processCpuMs)
        assertEquals(CpuOutcome.Unavailable(CpuFailure.TIMING_UNCERTAIN),
            calculateCpuMeasurement(first, timed(counters, 100L), null, 100L, 4096L))
        assertEquals(CpuOutcome.Unavailable(CpuFailure.TIMING_UNCERTAIN),
            calculateCpuMeasurement(first, second.copy(uptimeAfterMs = 124_000L), null, 100L, 4096L))
        assertEquals(CpuOutcome.Unavailable(CpuFailure.TIMING_UNCERTAIN), calculate(first, second))
    }
}
