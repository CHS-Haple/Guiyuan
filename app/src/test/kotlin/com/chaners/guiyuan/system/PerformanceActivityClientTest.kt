package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivityRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceActivityClientTest {
    private val token = "123e4567-e89b-42d3-a456-426614174000"
    private val visibilityReceiptsKey = "ccVisibilityReceipts"
    private val visibilityPairsKey = "ccVisibleHiddenPairs"
    private val publishEvent = "publish"
    private val clearEvent = "clear"
    private val sampleEvent = "sample"
    private val request = ActivityRequest(token, 10_000L, 42_000L)

    private fun event(
        tokenValue: String = token,
        build: String = "20261204-2041",
        session: String = "20261204-2041-4321-abc",
        start: String = "10300",
        end: String = "42000",
        extra: Map<String, String> = emptyMap(),
    ): String = DiagProtocol.format(
        event = "performance.activitySummary",
        component = "performance",
        state = "complete",
        fields = mapOf(
            "requestToken" to tokenValue,
            "sessionId" to session,
            "build" to build,
            "observedFromElapsedMs" to start,
            "observedUntilElapsedMs" to end,
            "modelEvaluations" to "99",
            "modelChanges" to "6",
            "redrawRequests" to "12",
            "completedDraws" to "9",
        ) + extra,
    )

    @Test
    fun parsesMatchingTokenCurrentSystemUiPidAndRuntimeGeneration() {
        val observed = parseModuleActivitySummary(listOf(event()), request, 4321)
        assertNotNull(observed)
        assertEquals("20261204-2041", observed?.runtimeBuild)
        assertEquals("20261204-2041-4321-abc", observed?.runtimeSessionId)
        assertEquals(99L, observed?.summary?.modelEvaluations)
        assertEquals(9L, observed?.summary?.completedDraws)
    }

    @Test
    fun rejectsDifferentTokenPidOrRuntimeSession() {
        assertNull(parseModuleActivitySummary(listOf(event(tokenValue = "other")), request, 4321))
        assertNull(parseModuleActivitySummary(listOf(event()), request, 1234))
        assertNull(parseModuleActivitySummary(listOf(event(session = "missing-4321-x")), request, 4321))
    }

    @Test
    fun rejectsMissingOrLateObservationAndPartialCounters() {
        assertNull(parseModuleActivitySummary(listOf(event(start = "9000")), request, 4321))
        assertNull(parseModuleActivitySummary(listOf(event(end = "41500")), request, 4321))
        assertNull(parseModuleActivitySummary(listOf(event(end = "50000")), request, 4321))
        assertNull(parseModuleActivitySummary(listOf(event(start = "42000", end = "43000")), request, 4321))
        assertNull(parseModuleActivitySummary(listOf(event(start = "42001", end = "44000")), request, 4321))
        assertNotNull(parseModuleActivitySummary(listOf(event(start = "41999", end = "44000")), request, 4321))
        assertNull(parseModuleActivitySummary(listOf(event().replace("modelChanges=6", "modelChanges=-1")), request, 4321))
        assertNull(parseModuleActivitySummary(emptyList(), request, 4321))
        assertNull(parseModuleActivitySummary(
            listOf(event().replace("schema=2", "schema=1")), request, 4321,
        ))
    }

    @Test
    fun incompleteOrFailedLogReadCannotProduceMeasuredActivity() {
        fun snapshot(result: RootShell.Result): DiagLogReader.Snapshot =
            DiagLogReader.Snapshot(
                source = DiagLogReader.Source.LspModules,
                result = result,
                lines = listOf(event()),
                sessionLines = listOf(event()),
            )

        val valid = RootShell.Result(
            exitCode = 0,
            output = event(),
            timedOut = false,
            error = null,
        )
        assertNotNull(parseVerifiedModuleActivitySummary(snapshot(valid), request, 4321))
        assertNull(parseVerifiedModuleActivitySummary(snapshot(valid.copy(truncated = true)), request, 4321))
        assertNull(parseVerifiedModuleActivitySummary(snapshot(valid.copy(exitCode = 1)), request, 4321))
        assertNull(parseVerifiedModuleActivitySummary(snapshot(valid.copy(timedOut = true)), request, 4321))
        assertNull(parseVerifiedModuleActivitySummary(snapshot(valid.copy(error = "access-denied")), request, 4321))
        assertTrue(valid.isSuccess)
        assertEquals(ModuleActivityOutcome.Unavailable(ModuleActivityFailure.LOG_OUTPUT_TRUNCATED),
            interpretModuleActivityLog(snapshot(valid.copy(truncated = true)), request, 4321))
        assertEquals(ModuleActivityOutcome.Unavailable(ModuleActivityFailure.LOG_CAPTURE_FAILED),
            interpretModuleActivityLog(snapshot(valid.copy(exitCode = 1)), request, 4321))
        assertEquals(ModuleActivityOutcome.Unavailable(ModuleActivityFailure.RESULT_NOT_OBSERVED),
            interpretModuleActivityLog(snapshot(valid).copy(sessionLines = emptyList()), request, 4321))
    }

    @Test
    fun selectsLatestMatchingSummaryWithoutCombiningGenerations() {
        val wrong = event(tokenValue = "different")
        val observed = parseModuleActivitySummary(listOf(wrong, event()), request, 4321)
        assertEquals(99L, observed?.summary?.modelEvaluations)
    }

    @Test
    fun cancellationDuringPublicationClearsOwnedToken() = runBlocking {
        val committed = CompletableDeferred<Unit>()
        val cleared = mutableListOf<ActivityRequest>()
        val job = launch {
            withOwnedActivityRequest(
                request,
                publish = { committed.complete(Unit); awaitCancellation() },
                clear = { yield(); cleared += it },
                sample = { error("cancelled publication must not sample") },
            )
        }
        committed.await()
        job.cancelAndJoin()
        assertEquals(listOf(request), cleared)
    }

    @Test
    fun cancellationDuringSampleAlsoClearsToken() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val cleared = mutableListOf<ActivityRequest>()
        val job = launch {
            withOwnedActivityRequest(
                request, publish = { true }, clear = { yield(); cleared += it },
                sample = { assertEquals(request, it); entered.complete(Unit); awaitCancellation() },
            )
        }
        entered.await()
        job.cancelAndJoin()
        assertEquals(listOf(request), cleared)
    }

    @Test
    fun uncertainPublicationIsClearedBeforeCpuOnlyFallback() = runBlocking {
        val events = mutableListOf<String>()
        val result = withOwnedActivityRequest(
            request,
            publish = {
                events += publishEvent
                false
            },
            clear = {
                assertEquals(request, it)
                events += clearEvent
            },
            sample = {
                assertNull(it)
                events += sampleEvent
                7
            },
        )
        assertEquals(7, result)
        assertEquals(listOf(publishEvent, clearEvent, sampleEvent), events)
    }

    @Test
    fun normalSampleClearsExactlyOnce() = runBlocking {
        val events = mutableListOf<String>()
        val result = withOwnedActivityRequest(
            request,
            publish = {
                events += publishEvent
                true
            },
            clear = {
                assertEquals(request, it)
                events += clearEvent
            },
            sample = {
                assertEquals(request, it)
                events += sampleEvent
                7
            },
        )
        assertEquals(7, result)
        assertEquals(listOf(publishEvent, sampleEvent, clearEvent), events)
    }

    @Test
    fun optionalVisibilityEvidenceNeverInventsCompletedCycles() {
        fun observed(extra: Map<String, String>) =
            requireNotNull(parseModuleActivitySummary(listOf(event(extra = extra)), request, 4321)).summary
        assertNull(observed(emptyMap()).ccVisibility)
        assertNull(observed(mapOf(visibilityReceiptsKey to "4")).ccVisibility)
        assertNull(observed(mapOf(visibilityReceiptsKey to "3", visibilityPairsKey to "2")).ccVisibility)
        assertNull(observed(mapOf(visibilityReceiptsKey to "0", visibilityPairsKey to "0")).ccVisibility)
        val valid = observed(mapOf(visibilityReceiptsKey to "12", visibilityPairsKey to "5"))
        assertEquals(5L, valid.ccVisibility?.visibleHiddenPairs)
        assertEquals(99L, valid.modelEvaluations)
    }
}
