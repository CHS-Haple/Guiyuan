package com.chaners.guiyuan.ui.components.liquid

import org.junit.Assert.assertEquals
import org.junit.Test

class LiquidFeedbackSpecTest {
    @Test fun portraitActionMaintainsGapFromTheVisiblePanelOrLensEdge() {
        // The selected lens is a sibling of the panel; their growth must not be added.
        val pressed = LiquidFeedbackSpec.PressedLensScale
        assertEquals(12.5f, liquidPortraitActionReachPx(
            8f, 84f, pressed, 0f, 4f,
        ), 0.001f)
        assertEquals(8f, liquidPortraitActionReachPx(
            8f, 84f, pressed, 168f, 4f,
        ), 0.001f)
        assertEquals(0f, liquidPortraitActionReachPx(
            0f, 84f, 1f, 0f, 4f,
        ), 0.001f)
        assertEquals(5.21f, liquidPortraitActionReachPx(
            4f, 84f, 1.2f, 0f, 4f,
        ), 0.001f)
    }

    @Test fun portraitGapFollowsTheExistingVelocityDeformationInsteadOfGuessing() {
        // The renderer's velocity stretch can exceed the old fixed 10% allowance.
        val stretched = liquidRenderedLensScaleX(LiquidFeedbackSpec.PressedLensScale, 10f)
        assertEquals(1.7410715f, stretched, 0.0001f)
        assertEquals(27.125f, liquidPortraitActionReachPx(
            8f, 84f, stretched, 0f, 4f,
        ), 0.01f)
        assertEquals(0f, liquidPortraitActionReachPx(
            0f, 0f, stretched, 0f, 4f,
        ), 0.001f)
    }

    @Test fun portraitEdgeHandoffIsContinuousAndNeverOverlaps() {
        val panel = 8f
        val band = 4f
        assertEquals(8f, liquidOuterReachPx(panel, 4f, band), 0.001f)
        assertEquals(9f, liquidOuterReachPx(panel, 8f, band), 0.001f)
        assertEquals(12f, liquidOuterReachPx(panel, 12f, band), 0.001f)
        val leftSlope = (liquidOuterReachPx(panel, 8f, band) -
            liquidOuterReachPx(panel, 7.99f, band)) / 0.01f
        val rightSlope = (liquidOuterReachPx(panel, 8.01f, band) -
            liquidOuterReachPx(panel, 8f, band)) / 0.01f
        assertEquals(0.5f, leftSlope, 0.01f)
        assertEquals(leftSlope, rightSlope, 0.01f)
        for (step in -100..100) {
            val lens = panel + step / 10f
            val reach = liquidOuterReachPx(panel, lens, band)
            org.junit.Assert.assertTrue(reach >= maxOf(panel, lens))
            org.junit.Assert.assertTrue(reach <= maxOf(panel, lens) + band / 4f)
        }
        assertEquals(0f, liquidOuterReachPx(0f, 0f, 0f), 0.001f)
    }

    @Test fun railMiddleLensDoesNotReserveTheLastTabsOverhang() {
        val pressed = LiquidFeedbackSpec.PressedLensScale
        assertEquals(0f, liquidRailVisibleLensOverhangPx(
            320f, 1.05f, 230f, pressed, 22f, 3f,
        ), 0.001f)
        assertEquals(0f, liquidRailVisibleLensOverhangPx(
            320f, 1.05f, 317f, 1f, 22f, 3f,
        ), 0.001f)
    }

    @Test fun railRightmostLensUsesItsCurrentSpringEvenDuringOvershoot() {
        val pressed = LiquidFeedbackSpec.PressedLensScale
        assertEquals(8.4f, liquidRailVisibleLensOverhangPx(
            320f, 1.05f, 317f, pressed, 22f, 3f,
        ), 0.001f)
        val overshoot = 1f + (pressed - 1f) * 1.1f
        assertEquals(9.555f, liquidRailVisibleLensOverhangPx(
            320f, 1.05f, 317f, overshoot, 22f, 3f,
        ), 0.001f)
    }

    @Test fun railEdgeHandoffUsesItsOwnInsetAndDoesNotSnap() {
        val pressed = LiquidFeedbackSpec.PressedLensScale
        assertEquals(0f, liquidRailVisibleLensOverhangPx(320f, 1f, 306f, pressed, 22f, 3f), 0.001f)
        assertEquals(0.75f, liquidRailVisibleLensOverhangPx(320f, 1f, 309f, pressed, 22f, 3f), 0.001f)
        assertEquals(3f, liquidRailVisibleLensOverhangPx(320f, 1f, 312f, pressed, 22f, 3f), 0.001f)
        assertEquals(0f, liquidRailVisibleLensOverhangPx(320f, 1f, 320f, 1f, 22f, 3f), 0.001f)
    }

    @Test fun compactPanelUsesThePortraitPressGrowth() {
        assertEquals(1f, liquidPanelPressScale(160f, 56f, 16f, 0f), 0.0001f)
        assertEquals(1.1f, liquidPanelPressScale(160f, 56f, 16f, 1f), 0.0001f)
    }

    @Test fun tallRailOnlyScalesByItsLongSide() {
        assertEquals(1.05f, liquidPanelPressScale(200f, 320f, 16f, 1f), 0.0001f)
        assertEquals(1f, liquidPanelPressScale(200f, 320f, 16f, -1f), 0.0001f)
    }
}
