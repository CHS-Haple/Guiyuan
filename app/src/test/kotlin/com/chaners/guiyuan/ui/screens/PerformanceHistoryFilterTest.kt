package com.chaners.guiyuan.ui.screens

import com.chaners.guiyuan.system.CpuFailure
import com.chaners.guiyuan.system.CpuOutcome
import com.chaners.guiyuan.system.PerformanceInterruption
import com.chaners.guiyuan.system.PerformanceResultSnapshot
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.system.planPerformance
import org.junit.Assert.assertEquals
import org.junit.Test

class PerformanceHistoryFilterTest {
    private val idle = planPerformance(PerformanceScenario.IDLE_APP, 120_000L)
    private val cc = planPerformance(PerformanceScenario.CONTROL_CENTER, 120_000L)
    private val rounds = listOf(PerformanceRound(CpuOutcome.Unavailable(CpuFailure.READ_UNAVAILABLE)))
    private val finished = PerformanceResultSnapshot(PerformanceState.Finished(idle, rounds), null, "finished")
    private val interrupted = PerformanceResultSnapshot(
        PerformanceState.Interrupted(idle, PerformanceInterruption.SCENE_LEFT, rounds), null, "interrupted",
    )
    private val cancelled = PerformanceResultSnapshot(PerformanceState.Cancelled(cc, rounds), null, "cancelled")
    private val records = listOf(cancelled, interrupted, finished)

    @Test
    fun projectStatusAndOrderComposeWithoutChangingStoredRecords() {
        assertEquals(records, HistoryFilter().visible(records))
        assertEquals(listOf(interrupted, finished), HistoryFilter(scenario = PerformanceScenario.IDLE_APP).visible(records))
        assertEquals(listOf(finished), HistoryFilter(scenario = PerformanceScenario.IDLE_APP, status = HistoryStatus.FINISHED).visible(records))
        assertEquals(listOf(cancelled), HistoryFilter(status = HistoryStatus.CANCELLED).visible(records))
        assertEquals(emptyList<PerformanceResultSnapshot>(), HistoryFilter(scenario = PerformanceScenario.CONTROL_CENTER, status = HistoryStatus.INTERRUPTED).visible(records))
        assertEquals(records.asReversed(), HistoryFilter(newestFirst = false).visible(records))
    }
}
