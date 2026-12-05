package com.chaners.guiyuan.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SystemUiCpuSnapshotTest {
    @Test
    fun parsesProcessStatsAndExcludesDuplicateGuestTicks() {
        val observed = requireNotNull(parseCpuSnapshot(cpuSnapshotFixture()))
        assertEquals(2345, observed.pid)
        assertEquals(4000L, observed.startTicks)
        assertEquals(150L, observed.processTicks)
        assertEquals(10000L, observed.systemTicks)
        assertEquals(1024L, observed.rssPages)
        assertEquals(58, observed.threads)
    }

    @Test
    fun invalidAndOverflowingCountersFailClosed() {
        assertNull(parseCpuSnapshot("not a cpu snapshot"))
        assertNull(parseCpuSnapshot(cpuSnapshotFixture(userTicks = -1)))
        assertNull(parseCpuSnapshot(cpuSnapshotFixture(userTicks = Long.MAX_VALUE)))
        assertNull(parseCpuSnapshot(cpuSnapshotFixture(totalTicks = -1)))
    }
}

internal fun cpuSnapshotFixture(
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
