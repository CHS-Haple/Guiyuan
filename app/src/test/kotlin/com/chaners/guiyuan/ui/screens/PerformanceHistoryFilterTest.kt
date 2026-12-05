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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import com.chaners.guiyuan.system.PerformanceHistoryState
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

    @Test
    fun resetFiltersPreservesIndependentOrdering() {
        val filter = HistoryFilter(PerformanceScenario.IDLE_APP, HistoryStatus.FINISHED, newestFirst = false)
        assertTrue(filter.hasFilters)
        assertEquals(HistoryFilter(newestFirst = false), filter.resetFilters())
        assertFalse(filter.resetFilters().hasFilters)
        assertEquals(records.asReversed(), filter.resetFilters().visible(records))
    }

    @Test
    fun longPressSelectsOnlyVisibleRecordAndBackClearsSelection() {
        val interaction = HistoryPageInteraction()
        val history = PerformanceHistoryState(records, loaded = true)
        var selecting = false
        interaction.filter = HistoryFilter(scenario = PerformanceScenario.IDLE_APP)
        val view = HistoryPageView(history, selecting, false, false, interaction)
        interaction.selectRecord(cancelled.id, view) { selecting = it }
        assertFalse(selecting)
        interaction.selectRecord(finished.id, view) { selecting = it }
        assertTrue(selecting)
        assertEquals(setOf(finished.id), interaction.checked)
        interaction.exitSelection { selecting = it }
        assertFalse(selecting)
        assertTrue(interaction.checked.isEmpty())
    }

    @Test
    fun detailDeleteWaitsForDismissalAndTargetsExactlyOneRecord() {
        val interaction = HistoryPageInteraction()
        val view = HistoryPageView(PerformanceHistoryState(records, loaded = true), false, false, false, interaction)
        interaction.details.open(finished)
        interaction.deleteFromDetails(cancelled.id, view)
        assertTrue(interaction.details.visible)
        interaction.deleteFromDetails(finished.id, view)
        assertFalse(interaction.details.visible)
        assertNull(interaction.deletion.value)
        interaction.details.finishDismiss()
        interaction.deliverDetailDeletion(true)
        assertEquals(HistoryDeletion(setOf(finished.id)), interaction.deletion.value)
        assertTrue(interaction.deletion.visible)
    }

    @Test
    fun deletingRecordRetainsExactTargetUntilDialogExit() {
        val interaction = HistoryPageInteraction()
        val first = HistoryDeletion(setOf(finished.id))
        val second = HistoryDeletion(setOf(cancelled.id))
        interaction.requestDelete(first, true)
        interaction.deletion.dismiss()
        interaction.requestDelete(second, true)
        assertEquals(first, interaction.deletion.value)
        assertFalse(interaction.deletion.visible)
        interaction.deletion.finishDismiss()
        interaction.requestDelete(second, true)
        assertEquals(second, interaction.deletion.value)
        assertTrue(interaction.deletion.visible)
    }
}
