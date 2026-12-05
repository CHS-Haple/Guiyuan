package com.chaners.guiyuan.system

import com.chaners.guiyuan.performance.ActivitySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerformanceActivityRelationshipsTest {
    private fun summary(evaluations: Long, changes: Long, requests: Long, draws: Long) =
        ActivitySummary("test", 1L, 60_001L, evaluations, changes, requests, draws)

    @Test
    fun observedRelationshipsDoNotClampDrawsToRequests() {
        val result = activityRelationships(summary(100L, 25L, 10L, 15L))
        assertEquals(25.0, requireNotNull(result.modelChangePercent), 0.0)
        assertEquals(1.5, requireNotNull(result.drawsPerRequest), 0.0)
    }

    @Test
    fun zeroDenominatorsAndInconsistentModelCountsAreUnavailable() {
        val empty = activityRelationships(summary(0L, 0L, 0L, 0L))
        assertNull(empty.modelChangePercent)
        assertNull(empty.drawsPerRequest)
        assertNull(activityRelationships(summary(2L, 3L, 4L, 1L)).modelChangePercent)
    }
}
