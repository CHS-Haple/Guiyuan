package com.chaners.guiyuan.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiStandardModeTest {
    @Test
    fun defaultsAndUnknownValuesAreOff() {
        assertEquals(WifiStandardMode.OFF, VisualCfg().wifiStandardMode)
        assertEquals(WifiStandardMode.OFF, WifiStandardMode.fromPersisted(null))
        assertEquals(WifiStandardMode.OFF, WifiStandardMode.fromPersisted("unknown"))
        WifiStandardMode.entries.forEach { mode ->
            assertEquals(mode, WifiStandardMode.fromPersisted(mode.persistedValue))
        }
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
