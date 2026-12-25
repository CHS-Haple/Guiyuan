package com.chaners.guiyuan.ui.glass

import org.junit.Assert.assertEquals
import org.junit.Test

/** Liquid rail owns vertical expansion gestures without taking scroll ownership. */
class LiquidRailGesturePolicyTest {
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
