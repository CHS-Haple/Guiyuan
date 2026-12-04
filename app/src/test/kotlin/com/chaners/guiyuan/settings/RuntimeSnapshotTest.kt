package com.chaners.guiyuan.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeSnapshotTest {
    @Test
    fun readsDefaultsWithoutWritingLocalPreferences() {
        val settings = VisualTestPreferences()
        val diagnostics = VisualTestPreferences()
        val feature = VisualTestPreferences()
        val visual = VisualTestPreferences()

        assertEquals(
            RuntimeSnapshot(
                settingsEntry = 0,
                settingsIcon = 0,
                level = DiagLevel.General.name,
                feature = FeatureCfg(),
                changedAtNs = 0L,
                visual = visual.readVisualCfg(),
            ),
            readRuntimeSnapshot(settings, diagnostics, feature, visual),
        )
        assertTrue(listOf(settings, diagnostics, feature, visual).all { it.writeCount == 0 })
    }

    @Test
    fun mirrorStagesAllRuntimeFieldsInOneCallerOwnedTransaction() {
        val settings = VisualTestPreferences()
        val diagnostics = VisualTestPreferences()
        val feature = VisualTestPreferences()
        val visual = VisualTestPreferences()
        val remote = VisualTestPreferences()
        settings.edit().putInt(SETTINGS_ENTRY_KEY, 1).putInt(SETTINGS_ENTRY_ICON_KEY, 2).apply()
        diagnostics.edit().putString(DIAG_LEVEL_KEY, DiagLevel.Detailed.name).apply()
        feature.edit()
            .putBoolean(FEATURE_ENABLED_KEY, false)
            .putBoolean(FEATURE_KEYGUARD_KEY, false)
            .putBoolean(FEATURE_AOD_KEY, true)
            .putInt(LOW_BATTERY_THRESHOLD_KEY, 15)
            .putLong(FEATURE_CHANGED_AT_NS_KEY, 42L)
            .apply()
        visual.edit().putVisualCfg(
            VisualCfg(
                layout = ContentLayout.BATTERY_CENTER,
                topChargingIconOnLeft = true,
                wifiStandardMode = WifiStandardMode.ALWAYS,
                vpnNetworkColor = 0xFF123456.toInt(),
            ),
        ).apply()
        remote.edit().putString("unrelated", "keep").apply()

        val snapshot = readRuntimeSnapshot(settings, diagnostics, feature, visual)
        val editor = remote.edit()
        val writes = remote.writeCount
        assertSame(editor, editor.putRuntimeSnapshot(snapshot, 71L))
        assertEquals(writes, remote.writeCount)
        assertFalse(remote.contains(FEATURE_CHANGED_AT_NS_KEY))
        assertTrue(editor.commit())
        assertEquals(writes + 1, remote.writeCount)

        assertEquals(1, remote.getInt(SETTINGS_ENTRY_KEY, 0))
        assertEquals(2, remote.getInt(SETTINGS_ENTRY_ICON_KEY, 0))
        assertEquals(DiagLevel.Detailed.name, remote.getString(DIAG_LEVEL_KEY, null))
        assertEquals(FeatureCfg(false, false, true, 15), remote.readFeatureCfg())
        assertEquals(42L, remote.getLong(FEATURE_CHANGED_AT_NS_KEY, 0L))
        assertEquals(71L, remote.getLong(NativeFontAxis.REQUEST_KEY, 0L))
        assertEquals(visual.readVisualCfg(), remote.readVisualCfg())
        assertEquals("keep", remote.getString("unrelated", null))
    }

    @Test
    fun mirrorsStoredDiagnosticStringWithoutDecodingIt() {
        val diagnostics = VisualTestPreferences()
        diagnostics.edit().putString(DIAG_LEVEL_KEY, "legacy-value").apply()
        val empty = VisualTestPreferences()
        val snapshot = readRuntimeSnapshot(empty, diagnostics, empty, empty)
        val remote = VisualTestPreferences()
        assertTrue(remote.edit().putRuntimeSnapshot(snapshot, 1L).commit())
        assertEquals("legacy-value", remote.getString(DIAG_LEVEL_KEY, null))
    }
}
