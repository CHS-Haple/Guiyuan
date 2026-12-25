package com.chaners.guiyuan.xposed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutMovePolicyTest {
    @Test
    fun gateResultBelongsOnlyToCompletedLayoutAndOneFrame() {
        val receipt = HomeLayoutMoveReceipt()
        receipt.record(true)
        assertNull(receipt.take())
        receipt.observeLayout { receipt.record(true) }
        assertTrue(receipt.hasDecision)
        assertEquals(true, receipt.take())
        assertFalse(receipt.hasDecision)
        assertNull(receipt.take())
        receipt.observeLayout { receipt.record(false) }
        assertEquals(false, receipt.take())
    }

    @Test
    fun ambiguousAndFailedLayoutsNeverReplayOldDecision() {
        val receipt = HomeLayoutMoveReceipt()
        receipt.observeLayout { receipt.record(true) }
        runCatching { receipt.observeLayout { receipt.record(true); error("layout failure") } }
        assertNull(receipt.take())
        receipt.observeLayout {
            receipt.record(true)
            receipt.observeLayout { receipt.record(false) }
        }
        assertNull(receipt.take())
        receipt.observeLayout { receipt.record(true); receipt.clear() }
        assertNull(receipt.take())
    }

    @Test
    fun duplicateGateReceiptsAreRejectedEvenWhenTheyAgree() {
        val receipt = HomeLayoutMoveReceipt()
        receipt.observeLayout {
            receipt.record(true)
            receipt.record(true)
        }
        assertFalse(receipt.hasDecision)
        assertNull(receipt.take())

        receipt.observeLayout {
            receipt.record(false)
            receipt.record(true)
        }
        assertFalse(receipt.hasDecision)
        assertNull(receipt.take())

        receipt.observeLayout { receipt.record(false) }
        assertEquals(false, receipt.take())
    }

    @Test
    fun clearingPendingDecisionDoesNotPoisonNextCompletedLayout() {
        val receipt = HomeLayoutMoveReceipt()
        receipt.observeLayout { receipt.record(true) }
        assertTrue(receipt.hasDecision)
        receipt.clear()
        assertFalse(receipt.hasDecision)
        assertNull(receipt.take())

        receipt.observeLayout { receipt.record(true) }
        assertEquals(true, receipt.take())
        assertNull(receipt.take())
    }

    @Test
    fun compensationPreservesPositionAndExcludesHostLayoutDelta() {
        assertEquals(60f, HomeLayoutMovePolicy.correction(480, 420, 0, 0), 0f)
        assertEquals(-60f, HomeLayoutMovePolicy.correction(420, 480, 0, 0), 0f)
        assertEquals(0f, HomeLayoutMovePolicy.correction(480, 420, 0, 60), 0f)
        // An interrupted show starts from the still-present translation.
        val correction = HomeLayoutMovePolicy.correction(420, 480, 0, 0)
        assertEquals(-35f, 25f + correction, 0f)
    }

    @Test
    fun ccSourceOffsetUsesNativeHostBasisWithoutChangingSize() {
        val host = floatArrayOf(300f, 54f, 600f, 0f, 0f, 108f)
        val normal = requireNotNull(CcCarrierGeometryPolicy.endAnchoredSlotGeometry(CcCarrierGeometryPolicy.SlotHostFrame(host, 600, 108), 105, false))
        val moving = requireNotNull(CcCarrierGeometryPolicy.endAnchoredSlotGeometry(CcCarrierGeometryPolicy.SlotHostFrame(host, 600, 108), 105, false, -30f))
        assertEquals(normal[0] - 30f, moving[0], 0f)
        for (index in 1..5) assertEquals(normal[index], moving[index], 0f)
    }
}
