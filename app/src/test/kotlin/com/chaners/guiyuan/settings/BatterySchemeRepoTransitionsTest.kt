package com.chaners.guiyuan.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression boundaries for the shared battery-color library and its active projection. */
class BatterySchemeRepoTransitionsTest {
    @Test
    fun customSchemeCapacityAndHolesReuseTheFirstFreeId() {
        val prefs = VisualTestPreferences()
        val repo = BatterySchemeRepo(prefs)
        val ids = (1..BATTERY_COLOR_SCHEME_CUSTOM_MAX).map { index ->
            repo.createCustom("Scheme $index", BATTERY_COLOR_SCHEME_HYPEROS_KEY)
        }
        assertEquals((1..BATTERY_COLOR_SCHEME_CUSTOM_MAX).toList(), ids)
        assertNull(repo.nextAvailableCustomId())
        val beforeFullAttempt = prefs.writeCount
        assertNull(repo.createCustom("Overflow", BATTERY_COLOR_SCHEME_HYPEROS_KEY))
        assertEquals(beforeFullAttempt, prefs.writeCount)

        repo.deleteCustom(2)
        assertEquals(2, repo.nextAvailableCustomId())
        assertEquals(2, repo.createCustom("Reused", BATTERY_COLOR_SCHEME_IOS_KEY))
        val library = repo.current()
        assertEquals(BATTERY_COLOR_SCHEME_CUSTOM_MAX, library.customSchemes.size)
        assertEquals(BATTERY_COLOR_SCHEME_HYPEROS_KEY, library.activeSchemeKey)
        assertEquals(BatteryBuiltInColorScheme.IOS, requireNotNull(library.customById(2)).baseTemplate)
        assertEquals((1..BATTERY_COLOR_SCHEME_CUSTOM_MAX).toSet(), library.customSchemes.map { it.id }.toSet())
    }

    @Test
    fun deletingActiveCustomRestoresItsTemplateAndRemovesAllCustomKeys() {
        val prefs = VisualTestPreferences()
        prefs.edit().putString("unrelated_setting", "preserve").apply()
        val repo = BatterySchemeRepo(prefs)
        val id = requireNotNull(repo.createCustom("My iOS", BATTERY_COLOR_SCHEME_IOS_KEY))
        repo.activateScheme(customSchemeKey(id))
        repo.setCustomColor(id, BatteryColorSlot.CHARGING, 0x002468AC)
        assertEquals(BatteryColorMode.CUSTOM, prefs.readVisualCfg().batteryColorModes.charging)
        assertEquals(0xFF2468AC.toInt(), prefs.readVisualCfg().batteryColorOverrides.charging)

        repo.deleteCustom(id)
        val library = repo.current()
        assertEquals(BATTERY_COLOR_SCHEME_IOS_KEY, library.activeSchemeKey)
        assertNull(library.customById(id))
        assertEquals(BatteryColorPreset.IOS_STYLE, prefs.readVisualCfg().batteryColorPreset)
        assertEquals(BatteryColorMode.PRESET, prefs.readVisualCfg().batteryColorModes.charging)
        assertNull(prefs.readVisualCfg().batteryColorOverrides.charging)
        assertFalse(prefs.all.keys.any { it.startsWith(customPrefix(id)) })
        assertEquals("preserve", prefs.getString("unrelated_setting", null))
    }

    @Test
    fun inactiveEditsCannotLeakIntoActiveProjectionAndSourceChangesRemainSynchronized() {
        val prefs = VisualTestPreferences()
        val repo = BatterySchemeRepo(prefs)
        val id = requireNotNull(repo.createCustom("Inactive", BATTERY_COLOR_SCHEME_HYPEROS_KEY))
        repo.setCustomColor(id, BatteryColorSlot.CHARGING, 0x00123456)
        assertEquals(BATTERY_COLOR_SCHEME_HYPEROS_KEY, repo.current().activeSchemeKey)
        assertNull(prefs.readVisualCfg().batteryColorOverrides.charging)
        assertEquals(
            0xFF123456.toInt(),
            requireNotNull(repo.current().customById(id)).entries.charging.customColor,
        )

        repo.activateScheme(customSchemeKey(id))
        assertEquals(0xFF123456.toInt(), prefs.readVisualCfg().batteryColorOverrides.charging)
        repo.setCustomSource(id, BatteryColorSlot.CHARGING, BatteryColorSchemeSource.FOLLOW_SYSTEM)
        assertEquals(BatteryColorMode.FOLLOW_SYSTEM, prefs.readVisualCfg().batteryColorModes.charging)
        assertNull(prefs.readVisualCfg().batteryColorOverrides.charging)

        repo.restoreCustomSlot(id, BatteryColorSlot.CHARGING)
        assertEquals(
            BatteryColorSchemeSource.HYPEROS,
            requireNotNull(repo.current().customById(id)).entries.charging.source,
        )
        assertEquals(BatteryColorMode.CUSTOM, prefs.readVisualCfg().batteryColorModes.charging)
        assertEquals(0xFF1DCD3A.toInt(), prefs.readVisualCfg().batteryColorOverrides.charging)
        assertTrue(prefs.contains(batteryColorModeKey(BatteryColorSlot.CHARGING)))
    }
}
