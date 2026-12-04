package com.chaners.guiyuan.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemUiCpuSamplerTest {
    @Test
    fun parsesProcessStatsWithSpacesAndParenthesesInComm() {
        val observed = SystemUiCpuSampler.parse(raw(processName = "com.android (systemui)"))
        requireNotNull(observed)
        assertEquals(2345, observed.pid)
        assertEquals(4000L, observed.startTicks)
        assertEquals(150L, observed.processTicks)
        assertEquals(10000L, observed.systemTicks)
    }

    @Test
    fun reportsSystemWideShareAndCpuTimeFromVerifiedClockRate() {
        val first = requireNotNull(SystemUiCpuSampler.parse(raw()))
        val second = requireNotNull(SystemUiCpuSampler.parse(
            raw(userTicks = 200L, kernelTicks = 50L, totalTicks = 20000L),
        ))
        val result = SystemUiCpuSampler.calculate(first, second, 5_000_000_000L, 100L)
        assertTrue(result is SystemUiCpuSampler.Outcome.Measured)
        val sample = (result as SystemUiCpuSampler.Outcome.Measured).value
        assertEquals(1.0, sample.cpuSharePercent, 0.0001)
        assertEquals(1000L, sample.processCpuMs)
        assertEquals(5000L, sample.elapsedMs)
        assertEquals(2345, sample.pid)
    }

    @Test
    fun processGenerationMustRemainStable() {
        val first = requireNotNull(SystemUiCpuSampler.parse(raw()))
        val restarted = requireNotNull(SystemUiCpuSampler.parse(
            raw(startTicks = 4001L, totalTicks = 20000L),
        ))
        val result = SystemUiCpuSampler.calculate(first, restarted, 5_000_000_000L, 100L)
        assertEquals(
            SystemUiCpuSampler.Outcome.Unavailable(SystemUiCpuSampler.Failure.PROCESS_RESTARTED),
            result,
        )
    }

    @Test
    fun malformedAndNegativeCountersDoNotProduceMetrics() {
        assertNull(SystemUiCpuSampler.parse("not a cpu snapshot"))
        assertNull(SystemUiCpuSampler.parse(raw(userTicks = -1)))
        assertNull(SystemUiCpuSampler.parse(raw(startTicks = 0)))
        val first = requireNotNull(SystemUiCpuSampler.parse(raw()))
        val backwards = requireNotNull(SystemUiCpuSampler.parse(raw(totalTicks = 9999L)))
        assertEquals(
            SystemUiCpuSampler.Outcome.Unavailable(SystemUiCpuSampler.Failure.INVALID_COUNTERS),
            SystemUiCpuSampler.calculate(first, backwards, 5_000_000_000L, 100L),
        )
    }

    @Test
    fun invalidClockRateDoesNotInventCpuMilliseconds() {
        val first = requireNotNull(SystemUiCpuSampler.parse(raw()))
        val second = requireNotNull(SystemUiCpuSampler.parse(
            raw(userTicks = 180L, kernelTicks = 50L, totalTicks = 20000L),
        ))
        val result = SystemUiCpuSampler.calculate(first, second, 5_000_000_000L, null)
        assertTrue(result is SystemUiCpuSampler.Outcome.Measured)
        assertNull((result as SystemUiCpuSampler.Outcome.Measured).value.processCpuMs)
    }

    private fun raw(
        processName: String = "com.android.systemui",
        pid: Int = 2345,
        userTicks: Long = 120L,
        kernelTicks: Long = 30L,
        startTicks: Long = 4000L,
        totalTicks: Long = 10000L,
    ): String {
        val fields = MutableList(20) { "0" }
        fields[0] = "S"
        fields[11] = userTicks.toString()
        fields[12] = kernelTicks.toString()
        fields[19] = startTicks.toString()
        return "pid=" + pid + "\n" +
            pid + " (" + processName + ") " + fields.joinToString(" ") + "\n" +
            "cpu " + totalTicks + " 0 0 0 0 0 0 0 9999 8888\n"
    }
}
