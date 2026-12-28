package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.performance.ActivityRequest
import com.chaners.guiyuan.performance.OwnedActivityEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class PerformanceOwnedActivityTest {
    @After
    fun reset() = PerfActivityCounters.retire()

    @Test
    fun onlyCurrentLeaseReceiptsAreIncluded() {
        val token = "123e4567-e89b-42d3-a456-426614174000"
        PerfOwnedWorkCounters.ownedActivity(OwnedActivityEvent.MAIN_DISPATCH_REJECTED)
        PerfActivityCounters.begin(ActivityRequest(token, 1_000L, 31_000L), 1_000L)
        repeat(3) { PerfOwnedWorkCounters.ownedActivity(OwnedActivityEvent.VISUAL_LISTENER_REGISTERED) }
        PerfOwnedWorkCounters.ownedActivity(OwnedActivityEvent.VISUAL_LISTENER_REMOVE_FAILED)
        PerfOwnedWorkCounters.ownedActivity(OwnedActivityEvent.MAIN_DISPATCH_HOST_ACCEPTED)
        val summary = requireNotNull(PerfActivityCounters.finish(token, 31_000L))
        val counts = requireNotNull(summary.ownedActivity).counts
        assertEquals(3L, counts[OwnedActivityEvent.VISUAL_LISTENER_REGISTERED.ordinal])
        assertEquals(1L, counts[OwnedActivityEvent.VISUAL_LISTENER_REMOVE_FAILED.ordinal])
        assertEquals(1L, counts[OwnedActivityEvent.MAIN_DISPATCH_HOST_ACCEPTED.ordinal])
        assertEquals(0L, counts[OwnedActivityEvent.MAIN_DISPATCH_REJECTED.ordinal])
        PerfOwnedWorkCounters.ownedActivity(OwnedActivityEvent.VISUAL_LISTENER_REGISTERED)
        assertEquals(3L, counts[OwnedActivityEvent.VISUAL_LISTENER_REGISTERED.ordinal])
    }
}
