package com.chaners.guiyuan.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnNetworkColorPersistenceTest {
    @Test
    fun fixedColorSelectionAndForegroundPreserveOnlyInactiveColor() {
        val prefs = VisualTestPreferences()
        val color = 0xFF123456.toInt()
        prefs.writeVpnNetworkColor(0x00123456)
        assertEquals(color, prefs.readVisualCfg().vpnNetworkColor)
        assertNull(prefs.readVisualCfg().vpnNetworkLastColor)
        prefs.writeVpnNetworkColor(null)
        prefs.writeVpnNetworkColor(null)
        assertNull(prefs.readVisualCfg().vpnNetworkColor)
        assertEquals(color, prefs.readVisualCfg().vpnNetworkLastColor)
        prefs.writeVpnNetworkColor(prefs.readVisualCfg().vpnNetworkLastColor)
        assertEquals(color, prefs.readVisualCfg().vpnNetworkColor)
        assertFalse(prefs.contains(VPN_NETWORK_LAST_COLOR_KEY))
    }

    @Test
    fun rememberedColorParticipatesInSnapshotAndBackup() {
        val prefs = VisualTestPreferences()
        val color = 0xFF345678.toInt()
        prefs.edit().putVisualCfg(VisualCfg(vpnNetworkLastColor = color)).apply()
        assertNull(prefs.readVisualCfg().vpnNetworkColor)
        assertTrue(prefs.readVisualBackup().profiles.all { it.vpnNetworkLastColor == color })
        assertTrue(isVisualPreferenceKey(VPN_NETWORK_LAST_COLOR_KEY))
        assertTrue(isBackupVisualKey(VPN_NETWORK_LAST_COLOR_KEY))
        val source = sampleBackup()
        val archive = source.copy(visual = source.visual.copy(
            profiles = source.visual.profiles.map { it.copy(vpnNetworkLastColor = color) },
        ))
        assertEquals(archive, ConfigBackupFormat.decode(ConfigBackupFormat.encode(archive)))
    }

    @Test
    fun oldFixedColorKeyKeepsExistingSelection() {
        val prefs = VisualTestPreferences()
        val color = 0xFF789ABC.toInt()
        prefs.edit().putInt(VPN_NETWORK_COLOR_KEY, color).apply()
        assertEquals(color, prefs.readVisualCfg().vpnNetworkColor)
        assertNull(prefs.readVisualCfg().vpnNetworkLastColor)
        prefs.writeVpnNetworkColor(null)
        assertEquals(color, prefs.readVisualCfg().vpnNetworkLastColor)
    }
}
