package com.chaners.guiyuan.settings

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Real settings writes must preserve separate battery display choices. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class VisualRepoBatteryPersistenceTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun clearPreferences() {
        context.getSharedPreferences(COMBINED_STATUS_VISUAL_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun chargingSidePreferenceSurvivesIconToggleAndLayoutChanges() {
        val repo = VisualRepo(context)
        repo.setLayout(ContentLayout.BATTERY_CENTER)
        repo.setTopChargingIconOnLeft(true)
        repo.setChargingIcon(false)
        assertFalse(repo.current().showChargingIcon)
        assertTrue(repo.current().topChargingIconOnLeft)

        repo.setChargingIcon(true)
        assertTrue(repo.current().showChargingIcon)
        assertTrue(repo.current().topChargingIconOnLeft)

        repo.setLayout(ContentLayout.MOBILE_CENTER)
        assertFalse(repo.current().topChargingIconOnLeft)
        repo.setLayout(ContentLayout.BATTERY_CENTER)
        assertTrue(VisualRepo(context).current().topChargingIconOnLeft)
    }

    @Test
    fun enablingPreviouslyHiddenBatteryReadoutInitializesOnlyUnsetOffset() {
        val repo = VisualRepo(context)
        repo.setLayout(ContentLayout.BATTERY_CENTER)
        repo.setTopReadout(false)
        repo.setTopReadout(true)
        assertEquals(topOffsetYRaw(5f), repo.current().topOffsetY, 0.001f)

        repo.setTopOffsetY(2.5f)
        repo.setTopReadout(false)
        repo.setTopReadout(true)
        assertEquals(topOffsetYRaw(2.5f), repo.current().topOffsetY, 0.001f)
    }

    @Test
    fun invalidChargingSizeNeverPersistsAsNonfiniteGeometry() {
        val repo = VisualRepo(context)
        repo.setTopChargingIconScale(Float.NaN)
        assertEquals(BATTERY_TOP_CHARGING_ICON_SCALE_DEFAULT, repo.current().topChargingIconScale, 0.001f)
        repo.setTopChargingIconScale(1.25f)
        assertEquals(topChargingIconScaleRaw(1.25f), repo.current().topChargingIconScale, 0.001f)
        repo.setTopChargingIconScale(Float.NEGATIVE_INFINITY)
        assertEquals(BATTERY_TOP_CHARGING_ICON_SCALE_DEFAULT, repo.current().topChargingIconScale, 0.001f)
    }

    @Test
    fun resetRestoresSharedAndLayoutScopedPreferencesTogether() {
        val repo = VisualRepo(context)
        repo.setLayout(ContentLayout.BATTERY_CENTER)
        repo.setDualSignal(true)
        repo.setTopChargingIconOnLeft(true)
        repo.setWifiStandardMode(WifiStandardMode.ALWAYS)
        repo.setVpnNetworkColor(0xFF112233.toInt())

        repo.resetToDefaults()
        val restored = VisualRepo(context).current()
        assertEquals(ContentLayout.NETWORK_CENTER, restored.layout)
        assertFalse(restored.dualSignal)
        assertFalse(restored.topChargingIconOnLeft)
        assertEquals(WifiStandardMode.OFF, restored.wifiStandardMode)
        assertNull(restored.vpnNetworkColor)
    }
}
