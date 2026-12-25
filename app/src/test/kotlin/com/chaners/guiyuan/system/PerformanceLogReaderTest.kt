package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivityRequest
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PerformanceLogReaderTest {
    @get:Rule val temp = TemporaryFolder()
    private val request = ActivityRequest("123e4567-e89b-42d3-a456-426614174000", 10_000L, 42_000L)
    private val session = "20261206-2055-4321-abc"
    private val moduleComponent = "module"
    private val loadedEvent = "module.loaded"
    private val logName = "modules.log"
    private val prefix = "[ 2026-12-06T18:55:54.554 1000: 4321: 4321 I/LSPosedFramework ] (com.android.systemui) [com.chaners.guiyuan,CombinedStatus,1,0,1] "
    private fun line(event: String, component: String, id: String = session, fields: Map<String, String> = emptyMap()) =
        prefix + DiagProtocol.format(event, component, "complete", fields + mapOf("sessionId" to id)) + "\n"

    private fun summary(token: String = request.token, id: String = session) =
        line("performance.activitySummary", "performance", id, mapOf(
            "requestToken" to token, "build" to "20261206-2055",
            "observedFromElapsedMs" to "10300", "observedUntilElapsedMs" to "42000",
            "modelEvaluations" to "2", "modelChanges" to "1", "redrawRequests" to "1", "completedDraws" to "1",
        ))

    @Test
    fun sourceFilteringKeepsCurrentTokenDespiteLargeUnrelatedHistory() = runBlocking {
        val dir = temp.newFolder()
        val log = File(dir, logName)
        val marker = line(loadedEvent, moduleComponent)
        val wanted = summary()
        val unrelated = line("network.state", "network", fields = mapOf("message" to "x".repeat(1024)))
        log.bufferedWriter().use { writer ->
            writer.write(marker)
            repeat(2300) { writer.write(unrelated) }
            writer.write(summary(token = "different"))
            writer.write(summary(id = "20261206-2055-5555-xyz"))
            writer.write(wanted)
            repeat(2300) { writer.write(unrelated) }
        }
        val captured = RootShell.execute(
            ProcessBuilder("grep", "-E", PerformanceLogReader.evidencePattern(request.token, 4321), log.absolutePath),
            timeoutSeconds = 5, cacheDir = dir,
        )
        assertTrue(captured.isSuccess)
        assertFalse(captured.truncated)
        val lines = DiagLogReader.filterModuleLines(captured.output)
        assertEquals(listOf(marker.trimEnd(), wanted.trimEnd()), lines)
        val snapshot = DiagLogReader.Snapshot(
            DiagLogReader.Source.LspModules, captured, lines, DiagLogSessions.latestSession(lines),
        )
        assertNotNull(parseVerifiedModuleActivitySummary(snapshot, request, 4321))
    }

    @Test
    fun generationMarkersRetainExistingRejectionBoundary() = runBlocking {
        val dir = temp.newFolder()
        val log = File(dir, logName).apply {
            writeText(line(loadedEvent, moduleComponent) + summary() +
                line("module.reloaded", moduleComponent, "20261206-2055-4321-new"))
        }
        val result = RootShell.execute(
            ProcessBuilder("grep", "-E", PerformanceLogReader.evidencePattern(request.token, 4321), log.absolutePath),
            timeoutSeconds = 5, cacheDir = dir,
        )
        val lines = DiagLogReader.filterModuleLines(result.output)
        val snapshot = DiagLogReader.Snapshot(
            DiagLogReader.Source.LspModules, result, lines, DiagLogSessions.latestSession(lines),
        )
        assertTrue(result.isSuccess)
        assertEquals(3, lines.size)
        assertNull(parseVerifiedModuleActivitySummary(snapshot, request, 4321))
    }
}
