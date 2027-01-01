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
        val ids = (1..SCHEME_CUSTOM_MAX).map { index ->
            repo.createCustom("Scheme $index", SCHEME_HYPEROS_KEY)
        }
        assertEquals((1..SCHEME_CUSTOM_MAX).toList(), ids)
        assertNull(repo.nextAvailableCustomId())
        val beforeFullAttempt = prefs.writeCount
        assertNull(repo.createCustom("Overflow", SCHEME_HYPEROS_KEY))
        assertEquals(beforeFullAttempt, prefs.writeCount)

        repo.deleteCustom(2)
        assertEquals(2, repo.nextAvailableCustomId())
        assertEquals(2, repo.createCustom("Reused", BATTERY_COLOR_SCHEME_IOS_KEY))
        val library = repo.current()
        assertEquals(SCHEME_CUSTOM_MAX, library.customSchemes.size)
        assertEquals(SCHEME_HYPEROS_KEY, library.activeSchemeKey)
        assertEquals(BatteryBuiltInColorScheme.IOS, requireNotNull(library.customById(2)).baseTemplate)
        assertEquals((1..SCHEME_CUSTOM_MAX).toSet(), library.customSchemes.map { it.id }.toSet())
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
    fun inactiveEditsStayIsolatedAndSourceChangesSync() {
        val prefs = VisualTestPreferences()
        val repo = BatterySchemeRepo(prefs)
        val id = requireNotNull(repo.createCustom("Inactive", SCHEME_HYPEROS_KEY))
        repo.setCustomColor(id, BatteryColorSlot.CHARGING, 0x00123456)
        assertEquals(SCHEME_HYPEROS_KEY, repo.current().activeSchemeKey)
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

        repo.setCustomSource(id, BatteryColorSlot.CHARGING, BatteryColorSchemeSource.HYPEROS)
        assertEquals(
            BatteryColorSchemeSource.HYPEROS,
            requireNotNull(repo.current().customById(id)).entries.charging.source,
        )
        assertEquals(BatteryColorMode.CUSTOM, prefs.readVisualCfg().batteryColorModes.charging)
        assertEquals(0xFF1DCD3A.toInt(), prefs.readVisualCfg().batteryColorOverrides.charging)
        assertTrue(prefs.contains(batteryColorModeKey(BatteryColorSlot.CHARGING)))
        // Style selection changes the active projection, not the remembered custom color.
        assertEquals(
            0xFF123456.toInt(),
            requireNotNull(repo.current().customById(id)).entries.charging.customColor,
        )
        repo.setCustomSource(id, BatteryColorSlot.CHARGING, BatteryColorSchemeSource.CUSTOM)
        assertEquals(0xFF123456.toInt(), prefs.readVisualCfg().batteryColorOverrides.charging)
    }

    @Test
    fun invalidSchemeActivationReturnsToHyperosWithoutDeletingCustomEntries() {
        val prefs = VisualTestPreferences()
        val repo = BatterySchemeRepo(prefs)
        val id = requireNotNull(repo.createCustom("Saved", BATTERY_COLOR_SCHEME_IOS_KEY))
        repo.activateScheme(customSchemeKey(id))
        repo.setCustomColor(id, BatteryColorSlot.CHARGING, 0x00123456)
        repo.activateScheme("custom:missing")
        assertEquals(SCHEME_HYPEROS_KEY, repo.current().activeSchemeKey)
        assertEquals(BatteryColorPreset.HYPEROS, prefs.readVisualCfg().batteryColorPreset)
        assertEquals(BatteryColorMode.PRESET, prefs.readVisualCfg().batteryColorModes.charging)
        assertNull(prefs.readVisualCfg().batteryColorOverrides.charging)
        assertEquals(0xFF123456.toInt(), requireNotNull(repo.current().customById(id)).entries.charging.customColor)
    }

    @Test
    fun removingInactiveCustomKeepsActiveProjectionAndNamespace() {
        val prefs = VisualTestPreferences()
        val repo = BatterySchemeRepo(prefs)
        val active = requireNotNull(repo.createCustom("Active", BATTERY_COLOR_SCHEME_IOS_KEY))
        val inactive = requireNotNull(repo.createCustom("Inactive", SCHEME_HYPEROS_KEY))
        repo.activateScheme(customSchemeKey(active))
        repo.setCustomColor(active, BatteryColorSlot.CHARGING, 0x002468AC)
        repo.setCustomColor(inactive, BatteryColorSlot.CHARGING, 0x00123456)
        repo.deleteCustom(inactive)
        assertEquals(customSchemeKey(active), repo.current().activeSchemeKey)
        assertNull(repo.current().customById(inactive))
        assertEquals(0xFF2468AC.toInt(), prefs.readVisualCfg().batteryColorOverrides.charging)
        assertEquals(BatteryColorMode.CUSTOM, prefs.readVisualCfg().batteryColorModes.charging)
        assertTrue(prefs.all.keys.any { it.startsWith(customPrefix(active)) })
        assertFalse(prefs.all.keys.any { it.startsWith(customPrefix(inactive)) })
    }
}
