package com.chaners.guiyuan.system

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PerformanceHistoryStoreTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun record() = PerformanceResultSnapshot(
        PerformanceState.Finished(
            planPerformance(PerformanceScenario.IDLE_APP, 120_000L, PerformanceMode.QUICK),
            listOf(PerformanceRound(
                CpuOutcome.Measured(CpuMeasurement(2345, 4000L, 60001L, 40L, 0.1, 600L, 1.0, null, null, 12, 13)),
                ModuleActivityOutcome.Measured(ModuleActivitySample(
                    com.chaners.guiyuan.performance.ActivitySummary("token", 1L, 60001L, 12, 2, 3, 4),
                    "old-module", "old-session",
                )),
            )),
        ),
        PerformanceReportContext(
            startedAt = "2026-12-05T12:00:00+08:00",
            endedAt = "2026-12-05T12:01:10+08:00",
            elapsedMs = 70_000L,
            appIdentity = PerformanceAppIdentity("old-version", "old-build", "old-package", "old-channel"),
            protocolVersion = 3,
        ),
    )

    @Test
    fun roundTripAndDeleteRetainOriginalEvidence() = runBlocking {
        val file = File(temporary.root, "history.json")
        val first = record()
        val second = record()
        val writer = PerformanceHistoryStore(file)
        assertTrue(writer.append(first))
        assertTrue(writer.append(second))
        val reopened = PerformanceHistoryStore(file)
        assertTrue(reopened.load())
        assertEquals(listOf(second, first), reopened.state.value.records)
        assertTrue(reopened.remove(setOf(first.id)))
        val afterDeletion = PerformanceHistoryStore(file)
        assertTrue(afterDeletion.load())
        assertEquals(listOf(second), afterDeletion.state.value.records)
        assertTrue(afterDeletion.clear())
        val empty = PerformanceHistoryStore(file)
        assertTrue(empty.load())
        assertTrue(empty.state.value.records.isEmpty())
    }

    @Test
    fun capacityEvictsOldestWithoutOverwritingOnOversizedNewRecord() = runBlocking {
        val file = File(temporary.root, "history.json")
        val store = PerformanceHistoryStore(file)
        val first = record().let { it.copy(reportContext = it.reportContext?.copy(capturedReport = "x".repeat(2_200_000))) }
        val second = record().let { it.copy(reportContext = it.reportContext?.copy(capturedReport = "y".repeat(2_200_000))) }
        assertTrue(store.append(first))
        assertTrue(store.append(second))
        assertEquals(listOf(second), store.state.value.records)
        val oversized = record().let { it.copy(reportContext = it.reportContext?.copy(capturedReport = "z".repeat(4_300_000))) }
        assertFalse(store.append(oversized))
        assertEquals(listOf(second), store.state.value.records)
        val reopened = PerformanceHistoryStore(file)
        assertTrue(reopened.load())
        assertEquals(listOf(second), reopened.state.value.records)
    }

    @Test
    fun abandonedReplacementIsRemovedAfterReadingCommittedHistory() = runBlocking {
        val file = File(temporary.root, "history.json")
        val saved = record()
        assertTrue(PerformanceHistoryStore(file).append(saved))
        val abandoned = File(temporary.root, "history.json.tmp").apply { writeText("uncommitted") }
        val reopened = PerformanceHistoryStore(file)
        assertTrue(reopened.load())
        assertEquals(listOf(saved), reopened.state.value.records)
        assertFalse(abandoned.exists())
    }

    @Test
    fun corruptHistoryIsNeverOverwrittenByNewRecord() = runBlocking {
        val file = File(temporary.root, "history.json").apply { writeText("broken") }
        val store = PerformanceHistoryStore(file)
        assertFalse(store.append(record()))
        assertTrue(store.state.value.failed)
        assertEquals("broken", file.readText())
    }

    @Test
    fun historicalBuildAndFrozenReportCannotBeReplacedByExportTimeBuild() {
        val record = record()
        val report = PerformanceReport.build(record.state, appBuild = "new-build", reportContext = record.reportContext)
        assertTrue(report.contains("installedAppBuild=old-build"))
        assertTrue(report.contains("testElapsedMs=70000"))
        val frozen = requireNotNull(record.reportContext).copy(capturedReport = report)
        assertEquals(report, PerformanceReport.build(record.state, appBuild = "another-build", reportContext = frozen))
    }
}
