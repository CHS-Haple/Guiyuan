package com.chaners.guiyuan.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SystemUiCpuSamplerTest {
    @Test
    fun parsesProcessStatsAndExcludesDuplicateGuestTicks() {
        val observed = requireNotNull(parseCpuSnapshot(raw()))
        assertEquals(2345, observed.pid)
        assertEquals(4000L, observed.startTicks)
        assertEquals(150L, observed.processTicks)
        assertEquals(10000L, observed.systemTicks)
        assertEquals(1024L, observed.rssPages)
        assertEquals(58, observed.threads)
    }

    @Test
    fun calculatesSystemShareCoreEquivalentAndMemoryUsingActualWindow() {
        val first = timed(requireNotNull(parseCpuSnapshot(raw())), 0)
        val second = timed(
            requireNotNull(parseCpuSnapshot(raw(userTicks = 220L, totalTicks = 34000L, rssPages = 1100L))),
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
        val first = timed(requireNotNull(parseCpuSnapshot(raw())), 0)
        val replaced = timed(first.counters.copy(startTicks = 4001L, systemTicks = 34000L), 30_100)
        val reset = timed(first.counters.copy(processTicks = 149, systemTicks = 34000L), 30_100)
        assertEquals(CpuOutcome.Unavailable(CpuFailure.PROCESS_RESTARTED), calculate(first, replaced))
        assertEquals(CpuOutcome.Unavailable(CpuFailure.INVALID_COUNTERS), calculate(first, reset))
    }

    @Test
    fun missingClockOrPageSizeDoesNotInventValues() {
        val first = timed(requireNotNull(parseCpuSnapshot(raw())), 0)
        val second = timed(first.counters.copy(processTicks = 160, systemTicks = 34000), 30_100)
        val sample = (calculateCpuMeasurement(first, second, PerformanceDuration.STANDARD, null, null) as CpuOutcome.Measured).value
        assertNull(sample.processCpuMs)
        assertNull(sample.coreEquivalentPercent)
        assertNull(sample.rssAfterBytes)
    }

    @Test
    fun rejectsSlowEndpointReadsSuspendAndLateCompletion() {
        val first = timed(requireNotNull(parseCpuSnapshot(raw())), 0)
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
    fun invalidAndOverflowingCountersFailClosed() {
        assertNull(parseCpuSnapshot("not a cpu snapshot"))
        assertNull(parseCpuSnapshot(raw(userTicks = -1)))
        assertNull(parseCpuSnapshot(raw(userTicks = Long.MAX_VALUE)))
        assertNull(parseCpuSnapshot(raw(totalTicks = -1)))
    }

    @Test
    fun unavailableOptionalMemoryOrThreadsDoNotInvalidateCpu() {
        val snapshot = requireNotNull(parseCpuSnapshot(raw(rssPages = -1, threads = 0)))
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

    private fun raw(
        userTicks: Long = 120L,
        totalTicks: Long = 10000L,
        rssPages: Long = 1024L,
        threads: Int = 58,
    ): String {
        val fields = MutableList(22) { "0" }
        fields[0] = "S"
        fields[11] = userTicks.toString()
        fields[12] = "30"
        fields[17] = threads.toString()
        fields[19] = "4000"
        fields[21] = rssPages.toString()
        return "pid=2345\n2345 (com.android (systemui)) " + fields.joinToString(" ") +
            "\ncpu " + totalTicks + " 0 0 0 0 0 0 0 9999 8888\n"
    }
}
