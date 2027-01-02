package com.chaners.guiyuan.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class VisualDotOffsetMigrationTest {
    @Test
    fun sparseActiveDualKeepsDefaultInsteadOfInactiveSingleOffset() {
        val prefs = VisualTestPreferences()
        val layout = ContentLayout.NETWORK_CENTER
        val inactive = visualProfileKey(layout, CURVED_SIGNAL_DOT_OFFSET_Y_KEY)
        val canonical = visualProfileKey(layout, MOBILE_SIGNAL_DOT_OFFSET_Y_KEY)
        prefs.edit()
            .putBoolean(DUAL_SIGNAL_ENABLED_KEY, true)
            .putBoolean(DUAL_PROFILES_INITIALIZED_KEY, true)
            .putInt(DOT_ARRANGEMENT_SCHEMA_KEY, 3)
            .putFloat(inactive, 7f)
            .apply()
        val priorWrites = prefs.writeCount

        migrateVisualPrefsIfNeeded(prefs)

        assertEquals(NETWORK_TOP_OFFSET_DEFAULT, prefs.getFloat(canonical, -99f), 0f)
        assertFalse(prefs.contains(inactive))
        assertEquals(priorWrites + 1, prefs.writeCount)
    }

    @Test
    fun combinedMigrationSelectsOffsetFromStagedSingleRowStyle() {
        val prefs = VisualTestPreferences()
        val layout = ContentLayout.BATTERY_CENTER
        val curved = visualProfileKey(layout, CURVED_SIGNAL_DOT_OFFSET_Y_KEY)
        val horizontal = visualProfileKey(layout, HORIZONTAL_SIGNAL_DOT_OFFSET_Y_KEY)
        prefs.edit()
            .putInt(DOT_ARRANGEMENT_SCHEMA_KEY, 3)
            .putString(SINGLE_ROW_DOT_STYLE_KEY, SignalDotArrangement.HORIZONTAL.persistedValue)
            .putFloat(curved, 3f)
            .putFloat(horizontal, -5f)
            .apply()

        migrateVisualPrefsIfNeeded(prefs)

        val current = prefs.readVisualCfg(false, layout)
        assertEquals(SignalDotArrangement.CURVED, current.singleRowDotArrangement)
        assertEquals(3f, current.activeSignalDotOffsetY, 0f)
        assertFalse(prefs.contains(curved))
        assertFalse(prefs.contains(horizontal))
    }

    @Test
    fun flattenedDualBankCannotReplaceStagedCanonicalDotStyle() {
        val prefs = VisualTestPreferences()
        val layout = ContentLayout.MOBILE_CENTER
        val canonical = visualProfileKey(layout, DUAL_ROW_DOT_ARRANGEMENT_KEY)
        val old = visualModeKey(true, canonical)
        prefs.edit()
            .putBoolean(DUAL_SIGNAL_ENABLED_KEY, true)
            .putBoolean(DUAL_PROFILES_INITIALIZED_KEY, true)
            .putInt(DOT_ARRANGEMENT_SCHEMA_KEY, 3)
            .putString(old, "unknown")
            .apply()

        migrateVisualPrefsIfNeeded(prefs)

        assertEquals(SignalDotArrangement.CURVED.persistedValue, prefs.getString(canonical, null))
        assertFalse(prefs.contains(old))
    }
}
