package com.chaners.guiyuan.settings

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Cover the remaining independent configuration writers using platform preferences. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class VisualRepoRemainingWritersTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun clearPreferences() {
        context.getSharedPreferences(COMBINED_STATUS_VISUAL_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun bothSidesOptionsSurviveSwitchingAwayFromDualMode() {
        val repo = VisualRepo(context)
        repo.setDualSignal(true)
        repo.setDualRowDotArrangement(SignalDotArrangement.BOTH_SIDES)
        repo.setBothSidesShowActivity(false)
        repo.setBothSidesHideIdleActivity(true)
        repo.setBothSidesBottomCharging(true)
        repo.setBothSidesActivityScale(1.1f)
        repo.setBothSidesActivityOffsetY(2f)
        repo.setBothSidesChargingOffsetY(-3f)

        repo.setDualSignal(false)
        val saved = VisualRepo(context).current()
        assertFalse(saved.bothSidesShowActivity)
        assertTrue(saved.bothSidesHideIdleActivity)
        assertTrue(saved.bothSidesBottomCharging)
        assertEquals(1.1f, saved.bothSidesActivityScale, 0.001f)
        assertEquals(2f, saved.bothSidesActivityOffsetY, 0.001f)
        assertEquals(-3f, saved.bothSidesChargingOffsetY, 0.001f)

        repo.setDualSignal(true)
        assertEquals(SignalDotArrangement.BOTH_SIDES, repo.current().dualRowDotArrangement)
    }

    @Test
    fun batteryColorFollowingAndControlCenterFlagsHaveDistinctScopes() {
        val repo = VisualRepo(context)
        repo.setLayout(ContentLayout.BATTERY_CENTER)
        repo.setMobileFollowsBatteryColor(true)
        repo.setCenterFollowsBatteryColor(true)
        repo.setTopTextFollowsBatteryColor(false)
        repo.setTopChargingIconFollowsBatteryColor(false)
        repo.setFillFollowsRetract(false)
        repo.setCcTintTransition(false)

        val battery = repo.current()
        assertTrue(battery.mobileFollowsBatteryColor)
        assertTrue(battery.centerFollowsBatteryColor)
        assertFalse(battery.topTextFollowsBatteryColor)
        assertFalse(battery.topChargingIconFollowsBatteryColor)
        assertFalse(battery.fillFollowsRetract)
        assertFalse(battery.ccTintTransition)

        repo.setLayout(ContentLayout.NETWORK_CENTER)
        val network = repo.current()
        assertFalse(network.mobileFollowsBatteryColor)
        assertFalse(network.centerFollowsBatteryColor)
        assertTrue(network.topTextFollowsBatteryColor)
        assertTrue(network.topChargingIconFollowsBatteryColor)
        assertFalse(network.fillFollowsRetract)
        assertFalse(network.ccTintTransition)
    }

    @Test
    fun independentSymbolBoundsRejectExtremeOrNonfiniteValues() {
        val repo = VisualRepo(context)
        repo.setWifiWeight(Int.MAX_VALUE)
        repo.setAirplaneWeight(Int.MIN_VALUE)
        repo.setMobileTypeWeight(Int.MAX_VALUE)
        repo.setAirplaneScale(Float.POSITIVE_INFINITY)
        repo.setNoSimScale(-5f)
        repo.setCombinedScale(9f)
        repo.setOuterWeightScale(Float.NaN)

        val saved = repo.current()
        assertEquals(WIFI_WEIGHT_MAX, saved.wifiWeight)
        assertEquals(AIRPLANE_WEIGHT_MIN, saved.airplaneWeight)
        assertEquals(MOBILE_TYPE_WEIGHT_MAX, saved.mobileTypeWeight)
        assertEquals(AIRPLANE_SIZE_SCALE_DEFAULT, saved.airplaneScale, 0.001f)
        assertEquals(NO_SIM_SIZE_SCALE_MIN, saved.noSimScale, 0.001f)
        assertEquals(COMBINED_SCALE_MAX, saved.combinedScale, 0.001f)
        assertEquals(OUTER_WEIGHT_SCALE_DEFAULT, saved.outerWeightScale, 0.001f)
    }

    @Test
    fun batteryTextAndBottomLabelGeometryRemainProfileSpecific() {
        val repo = VisualRepo(context)
        repo.setLayout(ContentLayout.NETWORK_CENTER)
        repo.setFixedLowerOpening(true)
        repo.setMobileTypeBottomOffsetY(3f)
        repo.setTopTextScale(1.2f)

        repo.setLayout(ContentLayout.BATTERY_CENTER)
        repo.setFixedLowerOpening(false)
        repo.setMobileTypeBottomOffsetY(-2f)
        repo.setTopTextScale(0.85f)

        repo.setLayout(ContentLayout.NETWORK_CENTER)
        val first = VisualRepo(context).current()
        assertTrue(first.fixedLowerOpening)
        assertEquals(3f, first.mobileTypeBottomOffsetY, 0.001f)
        assertEquals(topTextScaleRaw(1.2f), first.topTextScale, 0.001f)

        repo.setLayout(ContentLayout.BATTERY_CENTER)
        val second = repo.current()
        assertFalse(second.fixedLowerOpening)
        assertEquals(-2f, second.mobileTypeBottomOffsetY, 0.001f)
        assertEquals(topTextScaleRaw(0.85f), second.topTextScale, 0.001f)
    }
}
