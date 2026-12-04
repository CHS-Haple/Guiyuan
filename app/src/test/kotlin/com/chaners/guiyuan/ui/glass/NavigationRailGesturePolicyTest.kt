package com.chaners.guiyuan.ui.glass

import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pure rail touch policy: guard drag ownership during scroll, RTL and a morph. */
class NavigationRailGesturePolicyTest {
    @Test fun smallMotionRemainsPending() {
        assertEquals(RailGestureDecision.Pending, railGestureDecision(4f, 5f, 8f, true))
    }

    @Test fun horizontalDragInCollapsedRailIsAccepted() {
        assertEquals(RailGestureDecision.Drag, railGestureDecision(10f, 3f, 8f, true))
    }

    @Test fun verticalMovementWinsWhenDominant() {
        assertEquals(RailGestureDecision.Cancel, railGestureDecision(9f, 12f, 8f, true))
    }

    @Test fun expandedRailYieldsHorizontalDragToAncestor() {
        assertEquals(RailGestureDecision.Cancel, railGestureDecision(12f, 1f, 8f, false))
    }

    @Test fun verticalGestureAlwaysEscapes() {
        assertEquals(RailGestureDecision.Cancel, railGestureDecision(2f, 12f, 8f, false))
    }

    @Test fun equalAxisMotionUsesHorizontalGestureWhenBeyondSlop() {
        assertEquals(RailGestureDecision.Drag, railGestureDecision(10f, 10f, 8f, true))
    }

    @Test fun touchSlopBoundaryDoesNotStartDrag() {
        assertEquals(RailGestureDecision.Pending, railGestureDecision(8f, 0f, 8f, true))
    }

    @Test fun physicalDragDeltaFollowsLayoutDirection() {
        assertEquals(12f, railLogicalDelta(6f, 2f, LayoutDirection.Ltr), 0.001f)
        assertEquals(-12f, railLogicalDelta(6f, 2f, LayoutDirection.Rtl), 0.001f)
    }

    @Test fun expandedLiquidRailYieldsToScrollableContent() {
        assertEquals(RailGestureDecision.Drag, liquidRailGestureDecision(0f, 12f, 8f, false))
        assertEquals(RailGestureDecision.Cancel, liquidRailGestureDecision(0f, 12f, 8f, false, true))
        assertEquals(RailGestureDecision.Cancel, liquidRailGestureDecision(12f, 2f, 8f, false))
        assertEquals(RailGestureDecision.Pending, liquidRailGestureDecision(0f, 8f, 8f, false))
    }

    @Test fun collapsedLiquidRailKeepsHorizontalAxisOwnership() {
        assertEquals(RailGestureDecision.Drag, liquidRailGestureDecision(-12f, 2f, 8f, true, true))
        assertEquals(RailGestureDecision.Cancel, liquidRailGestureDecision(2f, -12f, 8f, true))
    }

    @Test fun liquidPreviewInterpolatesMeasuredRowsAndClampsOutside() {
        val centers = listOf(20f, 60f, 140f)
        assertEquals(0f, liquidRailPreviewAt(-10f, 0) { error("No measured rows") }, 0f)
        assertEquals(0f, liquidRailPreviewAt(10f, centers.size, centers::get), 0f)
        assertEquals(0.5f, liquidRailPreviewAt(40f, centers.size, centers::get), 0f)
        assertEquals(1.5f, liquidRailPreviewAt(100f, centers.size, centers::get), 0f)
        assertEquals(2f, liquidRailPreviewAt(200f, centers.size, centers::get), 0f)
    }
}
