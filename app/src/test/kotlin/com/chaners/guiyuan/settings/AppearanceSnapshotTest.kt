package com.chaners.guiyuan.settings

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import org.junit.Assert.assertEquals
import org.junit.Test
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

class AppearanceSnapshotTest {
    @Test
    fun migrationAndReadHaveDistinctDefaultResponsibilities() {
        val prefs = mutablePreferencesOf()
        assertEquals(Appearance(navContent = NavContent.IconOnly), readAppearance(prefs))
        assertEquals(emptyMap<Any, Any>(), prefs.asMap())
        migrateAppearance(prefs)
        val migrated = prefs.asMap().toMap()
        assertEquals(Appearance(), readAppearance(prefs))
        assertEquals(migrated, prefs.asMap())
    }

    @Test
    fun fullPersistedAppearanceIsDecodedWithoutWrites() {
        val prefs = mutablePreferencesOf(
            stringPreferencesKey("theme_mode") to ThemeMode.Dark.name,
            booleanPreferencesKey("top_bar_progressive_blur") to false,
            booleanPreferencesKey("dynamic_color_enabled") to true,
            booleanPreferencesKey("custom_palette_enabled") to true,
            booleanPreferencesKey("palette_preset_seed_enabled") to true,
            stringPreferencesKey("palette_preset_seed") to PaletteSeedPreset.GREEN.name,
            stringPreferencesKey("theme_color_spec") to ThemeColorSpec.Spec2025.name,
            stringPreferencesKey("theme_palette_style") to ThemePaletteStyle.Vibrant.name,
            booleanPreferencesKey("floating_navigation_bar_enabled") to false,
            booleanPreferencesKey("floating_navigation_touch_extension") to false,
            stringPreferencesKey("floating_navigation_style") to NavStyle.Liquid.name,
            stringPreferencesKey("floating_navigation_content") to NavContent.IconOnly.name,
            stringPreferencesKey("floating_navigation_liquid_mode") to LiquidMode.Clear.stored,
            booleanPreferencesKey("swipe_back_enabled") to false,
            intPreferencesKey("ui_scale_percent") to 125,
        )
        val before = prefs.asMap().toMap()
        assertEquals(
            Appearance(
                theme = ThemeMode.Dark,
                topBarProgressiveBlur = false,
                dynamicColor = true,
                paletteSource = PaletteSource.PRESET,
                paletteSeedPreset = PaletteSeedPreset.GREEN,
                colorSpec = ThemeColorSpec.Spec2025,
                paletteStyle = ThemePaletteStyle.Vibrant,
                navEnabled = false,
                navTouchExtension = false,
                navStyle = NavStyle.Liquid,
                navContent = NavContent.IconOnly,
                liquidMode = LiquidMode.Clear,
                swipeBack = false,
                uiScalePercent = 110,
            ),
            readAppearance(prefs),
        )
        assertEquals(before, prefs.asMap())
    }
}
