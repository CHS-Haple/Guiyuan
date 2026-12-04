package com.chaners.guiyuan.ui.glass

import org.junit.Assert.assertEquals
import org.junit.Test

class LiquidRailGestureTest {
    @Test fun collapsedIsHorizontalAndExpandedIsVertical() {
        assertEquals(RailGestureDecision.Drag, liquidRailGestureDecision(16f, 2f, 8f, true))
        assertEquals(RailGestureDecision.Cancel, liquidRailGestureDecision(2f, 16f, 8f, true))
        assertEquals(RailGestureDecision.Drag, liquidRailGestureDecision(2f, 16f, 8f, false))
        assertEquals(RailGestureDecision.Cancel, liquidRailGestureDecision(16f, 2f, 8f, false))
        assertEquals(RailGestureDecision.Pending, liquidRailGestureDecision(3f, 4f, 8f, false))
    }

    @Test fun overflowingExpandedLiquidYieldsVerticalDragToNativeScroll() {
        assertEquals(RailGestureDecision.Cancel, liquidRailGestureDecision(1f, 16f, 8f, false, verticalScrollAvailable = true))
        assertEquals(RailGestureDecision.Drag, liquidRailGestureDecision(1f, 16f, 8f, false, verticalScrollAvailable = false))
        assertEquals(RailGestureDecision.Pending, liquidRailGestureDecision(1f, 2f, 8f, false, verticalScrollAvailable = true))
        assertEquals(RailGestureDecision.Cancel, liquidRailGestureDecision(16f, 1f, 8f, false, verticalScrollAvailable = true))
    }

    @Test fun bothDragDirectionsAreAcceptedOnTheirOwnAxis() {
        assertEquals(RailGestureDecision.Drag, liquidRailGestureDecision(-16f, 1f, 8f, true))
        assertEquals(RailGestureDecision.Drag, liquidRailGestureDecision(16f, 1f, 8f, true))
        assertEquals(RailGestureDecision.Drag, liquidRailGestureDecision(1f, -16f, 8f, false))
        assertEquals(RailGestureDecision.Drag, liquidRailGestureDecision(1f, 16f, 8f, false))
    }

    @Test fun rowPreviewContinuouslyInterpolatesAndClamps() {
        val centres = listOf(50f, 130f, 210f)
        assertEquals(0f, liquidRailPreviewAt(10f, centres.size, centres::get), 0.001f)
        assertEquals(0.5f, liquidRailPreviewAt(90f, centres.size, centres::get), 0.001f)
        assertEquals(1.5f, liquidRailPreviewAt(170f, centres.size, centres::get), 0.001f)
        assertEquals(2f, liquidRailPreviewAt(300f, centres.size, centres::get), 0.001f)
    }

    @Test fun rowPreviewHandlesEmptySingleAndCoincidentCentres() {
        assertEquals(0f, liquidRailPreviewAt(10f, 0) { error("No centre") }, 0.001f)
        assertEquals(0f, liquidRailPreviewAt(100f, 1) { 50f }, 0.001f)
        val centres = listOf(50f, 50f, 130f)
        assertEquals(0f, liquidRailPreviewAt(50f, centres.size, centres::get), 0.001f)
        assertEquals(1.5f, liquidRailPreviewAt(90f, centres.size, centres::get), 0.001f)
    }

    @Test fun collapsedRailDoesNotStealVerticalScrollWhenAnAncestorCanScroll() {
        assertEquals(
            RailGestureDecision.Cancel,
            liquidRailGestureDecision(2f, 12f, 8f, horizontal = true, verticalScrollAvailable = true),
        )
        assertEquals(
            RailGestureDecision.Drag,
            liquidRailGestureDecision(12f, 2f, 8f, horizontal = true, verticalScrollAvailable = true),
        )
    }

    @Test fun reversedDiagonalMotionRemainsPendingUntilDominanceIsEstablished() {
        assertEquals(RailGestureDecision.Pending, liquidRailGestureDecision(-8f, -8f, 8f, false))
        assertEquals(RailGestureDecision.Cancel, liquidRailGestureDecision(-10f, -9f, 8f, false))
        assertEquals(RailGestureDecision.Drag, liquidRailGestureDecision(-3f, -10f, 8f, false))
    }
}
