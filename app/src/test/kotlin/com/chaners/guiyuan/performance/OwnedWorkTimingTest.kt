package com.chaners.guiyuan.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OwnedWorkTimingTest {
    @Test
    fun wirePreservesStablePathOrderAndRejectsMissingOrImpossibleEvidence() {
        val empty = ActivityPathTiming(0L, 0L, 0L, listOf(0L, 0L, 0L, 0L))
        val one = ActivityPathTiming(1L, 6_000_000L, 6_000_000L, listOf(0L, 0L, 1L, 0L))
        val valid = OwnedWorkTiming(listOf(one, empty, one, empty))
        val wire = requireNotNull(valid.encode())
        assertEquals(valid, OwnedWorkTiming.decode(wire))
        assertNull(OwnedWorkTiming.decode(null))
        assertNull(OwnedWorkTiming.decode(wire + ",0"))
        assertNull(OwnedWorkTiming.decode(wire.replaceFirst("6000000", "2")))
        assertEquals(listOf(8, 9, 10, 11), OwnedWorkPath.entries.map { it.slowPath.ordinal })
    }
}
