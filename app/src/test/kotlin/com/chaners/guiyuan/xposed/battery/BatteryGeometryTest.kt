package com.chaners.guiyuan.xposed.battery

import org.junit.Assert.assertEquals
import org.junit.Test

class BatteryGeometryTest {
    @Test
    fun trailingClearanceUsesMeasuredBearingWithSizeRelativeLimit() {
        assertEquals(0.5f, batteryTopTrailingClearance(25.5f, 25f, 24f), 0.0001f)
        assertEquals(3f, batteryTopTrailingClearance(28f, 24f, 24f), 0.0001f)
        assertEquals(1.5f, batteryTopTrailingClearance(14f, 12f, 12f), 0.0001f)
        assertEquals(0f, batteryTopTrailingClearance(23f, 25f, 24f), 0.0001f)
        assertEquals(0f, batteryTopTrailingClearance(Float.NaN, 25f, 24f), 0.0001f)
    }

    @Test
    fun opticalDefaultKeepsDesignPlacementIndependentFromClipping() {
        val base =
            batteryTopBaseCenterY(
                preferredCenterY = 16f,
                defaultOpticalRise = 1.5f,
            )

        assertEquals(14.5f, base, 0.0001f)
    }

    @Test
    fun uiZeroKeepsAcceptedRawPlusThreePosition() {
        val center =
            batteryTopCenterY(
                baseCenterY = 14.5f,
                requestedOffset = 3f,
            )

        assertEquals(11.5f, center, 0.0001f)
    }

    @Test
    fun positiveOffsetRemainsLiteralInsteadOfFlatteningAtOldSafeTop() {
        val center =
            batteryTopCenterY(
                baseCenterY = 14.5f,
                requestedOffset = 13f,
            )

        assertEquals(1.5f, center, 0.0001f)
    }

    @Test
    fun negativeOffsetRemainsLiteralDownwardTravel() {
        val center =
            batteryTopCenterY(
                baseCenterY = 14.5f,
                requestedOffset = -7f,
            )

        assertEquals(21.5f, center, 0.0001f)
    }

    @Test
    fun overflowIsZeroWhenVisibleInkStaysInsideLogicalViewport() {
        val overflow =
            batteryTopOverflowPx(
                transformScale = 0.875f,
                transformOffsetY = 1.5f,
                contentTopY = 2f,
            )

        assertEquals(0, overflow)
    }

    @Test
    fun overflowExpandsPhysicalSurfaceInsteadOfClampingRequestedY() {
        val overflow =
            batteryTopOverflowPx(
                transformScale = 0.875f,
                transformOffsetY = 1.5f,
                contentTopY = -8f,
            )

        assertEquals(7, overflow)
    }

    @Test
    fun nonFiniteManualOffsetFallsBackToOpticalBase() {
        val center =
            batteryTopCenterY(
                baseCenterY = 14.5f,
                requestedOffset = Float.NaN,
            )

        assertEquals(14.5f, center, 0.0001f)
    }
}
