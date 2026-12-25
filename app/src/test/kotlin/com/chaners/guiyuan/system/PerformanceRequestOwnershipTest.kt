package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivityRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceRequestOwnershipTest {
    private val request = ActivityRequest("123e4567-e89b-42d3-a456-426614174000", 10_000L, 42_000L)
    private val publishEvent = "publish"
    private val clearEvent = "clear"
    private val sampleEvent = "sample"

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
    fun manualLeaseRenewsSameTokenUntilExplicitCompletion() = runBlocking {
        val initial = requireNotNull(ActivityRequest.startManual(request.token, 10_000L))
        val times = ArrayDeque(listOf(25_000L, 40_000L, 55_000L, 70_000L))
        val commands = mutableListOf<ActivityRequest>()
        val final = maintainManualActivityRequest(
            initial,
            awaitStop = { times.size == 1 },
            now = { times.removeFirst() },
            write = { previous, next ->
                assertEquals(commands.lastOrNull() ?: initial, previous)
                commands += next
                true
            },
        )
        assertEquals(4, commands.size)
        assertEquals(70_000L, final?.finishElapsedMs)
        assertEquals(initial.token, final?.token)
        assertEquals(initial.createdElapsedMs, final?.createdElapsedMs)
    }

    @Test
    fun failedManualRenewalDoesNotReplayOrStartAnotherToken() = runBlocking {
        val initial = requireNotNull(ActivityRequest.startManual(request.token, 10_000L))
        var writes = 0
        val final = maintainManualActivityRequest(
            initial, awaitStop = { false }, now = { 25_000L },
            write = { _, _ -> writes++; false },
        )
        assertNull(final)
        assertEquals(1, writes)
    }
}
