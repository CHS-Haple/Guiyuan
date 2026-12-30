package com.chaners.guiyuan.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class VisualCfgProfileDefaultsTest {
    @Test
    fun newBatteryVisualControlsKeepRequestedDefaults() {
        val settings = VisualCfg()

        assertEquals(ContentLayout.NETWORK_CENTER, settings.layout)
        assertEquals(true, settings.topTextFollowsBatteryColor)
        assertEquals(true, settings.showChargingIcon)
        assertEquals(true, settings.topChargingIconFollowsBatteryColor)
    }

    @Test
    fun persistedLayoutFallsBackToNetworkCenter() {
        assertEquals(
            ContentLayout.NETWORK_CENTER,
            ContentLayout.fromPersisted("unknown"),
        )
        assertEquals(
            ContentLayout.BATTERY_CENTER,
            ContentLayout.fromPersisted("battery_center"),
        )
    }


    @Test
    fun allProfilesUseRequestedTopScaleDefaults() {
        assertEquals(1.2f, BATTERY_TOP_TEXT_UI_SCALE_DEFAULT, 0.0001f)
        assertEquals(1f, TOP_CHARGE_ICON_UI_SCALE_DEFAULT, 0.0001f)
        for (layout in ContentLayout.entries) {
            val settings = VisualCfg(layout = layout)
            assertEquals(1.2f, topTextUiScale(settings.topTextScale), 0.0001f)
            assertEquals(1f, topChargingIconUiScale(settings.topChargingIconScale), 0.0001f)
        }
        assertEquals(0.8f, mobileTypeScaleDefault(ContentLayout.BATTERY_CENTER), 0.0001f)
    }


    @Test
    fun directBatteryCenteredSettingsConstructionUsesProfileDefaults() {
        val settings =
            VisualCfg(
                layout = ContentLayout.BATTERY_CENTER,
            )

        assertEquals(true, settings.showTopReadout)
        assertEquals(
            1.2f,
            topTextUiScale(settings.topTextScale),
            0.0001f,
        )
        assertEquals(
            1f,
            topChargingIconUiScale(settings.topChargingIconScale),
            0.0001f,
        )
        assertEquals(0.8f, settings.mobileTypeScale, 0.0001f)
    }

    @Test
    fun mobileTypeOffsetDefaultOnlyChangesBatteryCenteredLayout() {
        for (layout in ContentLayout.entries) {
            val expected = if (layout == ContentLayout.BATTERY_CENTER) 3f else 0f
            assertEquals(expected, VisualCfg(layout = layout).mobileTypeOffsetY, 0f)
            assertEquals(0f, VisualCfg(layout = layout).wifiOffsetY, 0f)
            assertEquals(0f, VisualCfg(layout = layout, mobileTypeOffsetY = 0f).normalized().mobileTypeOffsetY, 0f)
        }
    }

    @Test
    fun mobileTypeOffsetDefaultsPreserveExplicitZeroAndLegacyOffset() {
        val prefs = VisualTestPreferences()
        val layout = ContentLayout.BATTERY_CENTER
        for (profile in ContentLayout.entries) {
            val expected = if (profile == layout) 3f else 0f
            assertEquals(expected, prefs.readVisualCfg(layoutOverride = profile).mobileTypeOffsetY, 0f)
        }
        val key = visualProfileKey(layout, MOBILE_TYPE_VERTICAL_OFFSET_KEY)
        val legacyKey = visualProfileKey(layout, BATTERY_TOP_OFFSET_Y_KEY)
        prefs.edit().putFloat(legacyKey, topOffsetYRaw(0f)).apply()
        assertEquals(0f, prefs.readVisualCfg(layoutOverride = layout).mobileTypeOffsetY, 0f)
        prefs.edit().putFloat(legacyKey, topOffsetYRaw(5f)).putFloat(key, 0f).apply()
        assertEquals(0f, prefs.readVisualCfg(layoutOverride = layout).mobileTypeOffsetY, 0f)
        assertEquals(5f, prefs.readVisualCfg(layoutOverride = layout).wifiOffsetY, 0f)
        prefs.edit().remove(key).remove(legacyKey).apply()
        assertEquals(3f, prefs.readVisualCfg(layoutOverride = layout).mobileTypeOffsetY, 0f)
        assertFalse(prefs.contains(key))
        val cfg = prefs.readVisualCfg(layoutOverride = layout)
        val remote = VisualTestPreferences()
        remote.edit().putVisualCfg(cfg).apply()
        assertEquals(3f, remote.readVisualCfg().mobileTypeOffsetY, 0f)
    }

    @Test
    fun batteryCenteredDefaultChangePreservesExplicitTextScale() {
        val layout = ContentLayout.BATTERY_CENTER
        val previous = topTextScaleRaw(1.3f)
        assertEquals(1.3f, topTextUiScale(VisualCfg(layout = layout, topTextScale = previous).normalized().topTextScale), 0.0001f)
    }

    @Test
    fun networkCenteredProfileUsesNativeMobileScaleDefault() {
        assertEquals(1f, mobileTypeScaleDefault(ContentLayout.NETWORK_CENTER), 0.0001f)
    }

    @Test
    fun chargingScaleRebasesOld105PercentAndKeepsStoredPhysicalValues() {
        val oldReference = 1.65f
        val old105 = oldReference * 1.05f
        for (layout in ContentLayout.entries) {
            assertEquals(old105, VisualCfg(layout = layout).topChargingIconScale, 0.0001f)
            assertEquals(1f, topChargingIconUiScale(VisualCfg(layout = layout).topChargingIconScale), 0.0001f)
        }
        assertEquals(old105, topChargingIconScaleRaw(1f), 0.0001f)
        assertEquals(oldReference, VisualCfg(topChargingIconScale = oldReference).normalized().topChargingIconScale, 0.0001f)
        assertEquals(1f / 1.05f, topChargingIconUiScale(oldReference), 0.0001f)
        assertEquals(1.05f, old105 / TOP_CHARGE_ICON_RENDER_SCALE_REF, 0.0001f)
        assertEquals(old105, topChargingIconScaleRaw(Float.NaN), 0.0001f)
    }

    @Test
    fun batteryTopScaleRangesAreFortyToOneHundredSixtyPercent() {
        assertEquals(0.4f, TOP_TEXT_UI_SCALE_MIN, 0.0001f)
        assertEquals(1.6f, TOP_TEXT_UI_SCALE_MAX, 0.0001f)
        assertEquals(0.4f, TOP_CHARGE_ICON_UI_SCALE_MIN, 0.0001f)
        assertEquals(1.6f, TOP_CHARGE_ICON_UI_SCALE_MAX, 0.0001f)

        assertEquals(
            0.4f,
            topTextUiScale(0f),
            0.0001f,
        )
        assertEquals(
            1.6f,
            topTextUiScale(Float.MAX_VALUE),
            0.0001f,
        )
        assertEquals(
            0.4f,
            topChargingIconUiScale(0f),
            0.0001f,
        )
        assertEquals(
            1.6f,
            topChargingIconUiScale(Float.MAX_VALUE),
            0.0001f,
        )
    }
}
