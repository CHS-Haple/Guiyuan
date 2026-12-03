package com.chaners.guiyuan.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiStandardModeTest {
    @Test
    fun defaultsAndUnknownValuesAreOff() {
        assertEquals(WifiStandardMode.OFF, VisualCfg().wifiStandardMode)
        assertEquals(1f, VisualCfg().wifiStandardScale, 0f)
        assertEquals(WifiStandardMode.OFF, WifiStandardMode.fromPersisted(null))
        assertEquals(WifiStandardMode.OFF, WifiStandardMode.fromPersisted("unknown"))
        WifiStandardMode.entries.forEach { mode ->
            assertEquals(mode, WifiStandardMode.fromPersisted(mode.persistedValue))
        }
    }

    @Test
    fun standardScaleIsBoundedAndShared() {
        assertEquals(WIFI_STANDARD_SIZE_SCALE_MIN, VisualCfg(wifiStandardScale = -1f).normalized().wifiStandardScale, 0f)
        assertEquals(WIFI_STANDARD_SIZE_SCALE_MAX, VisualCfg(wifiStandardScale = 3f).normalized().wifiStandardScale, 0f)
        assertEquals(1f, VisualCfg(wifiStandardScale = Float.NaN).normalized().wifiStandardScale, 0f)
        assertTrue(isVisualPreferenceKey(WIFI_STANDARD_SIZE_SCALE_KEY))
        assertTrue(isBackupVisualKey(WIFI_STANDARD_SIZE_SCALE_KEY))
        assertFalse(WIFI_STANDARD_SIZE_SCALE_KEY in PROFILE_VISUAL_BASE_KEYS)
    }

    @Test
    fun weightPreservesNativeDefaultAndParticipatesInRemoteAndBackupSync() {
        assertEquals(0, VisualCfg().wifiStandardWeight)
        assertEquals(0, VisualCfg(wifiStandardWeight = -1).normalized().wifiStandardWeight)
        assertEquals(1000, VisualCfg(wifiStandardWeight = 1001).normalized().wifiStandardWeight)
        assertTrue(isVisualPreferenceKey(WIFI_STANDARD_WEIGHT_KEY))
        assertTrue(isBackupVisualKey(WIFI_STANDARD_WEIGHT_KEY))
        assertTrue(WIFI_STANDARD_WEIGHT_KEY in GLOBAL_VISUAL_KEYS)
        assertFalse(WIFI_STANDARD_WEIGHT_KEY in PROFILE_VISUAL_BASE_KEYS)
    }

    @Test
    fun modeIsGlobalAndParticipatesInRemoteAndBackupSync() {
        assertTrue(isVisualPreferenceKey(WIFI_STANDARD_MODE_KEY))
        assertTrue(isBackupVisualKey(WIFI_STANDARD_MODE_KEY))
        assertTrue(WIFI_STANDARD_MODE_KEY in GLOBAL_VISUAL_KEYS)
        assertFalse(WIFI_STANDARD_MODE_KEY in PROFILE_VISUAL_BASE_KEYS)
        ContentLayout.entries.forEach { layout ->
            assertFalse(isVisualPreferenceKey(visualProfileKey(layout, WIFI_STANDARD_MODE_KEY)))
        }
    }
}
