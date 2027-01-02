package com.chaners.guiyuan.settings

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

internal enum class ThemeMode {
    System,
    Light,
    Dark,
}

internal enum class NavStyle {
    Standard,
    Blur,
    Glass,
    Liquid,
}

internal enum class NavContent {
    IconOnly,
    IconAndText,
}

internal enum class LiquidMode(val stored: String) {
    Blur("Blur8"),
    Balanced("Balanced"),
    Clear("Clear"),
}

internal data class Appearance(
    val theme: ThemeMode = ThemeMode.System,
    val topBarProgressiveBlur: Boolean = true,
    val dynamicColor: Boolean = false,
    val paletteSource: PaletteSource = PaletteSource.SYSTEM,
    val paletteSeedPreset: PaletteSeedPreset = PaletteSeedPreset.BLUE,
    val colorSpec: ThemeColorSpec = ThemeColorSpec.Spec2021,
    val paletteStyle: ThemePaletteStyle = ThemePaletteStyle.TonalSpot,
    val navEnabled: Boolean = true,
    val navTouchExtension: Boolean = true,
    val navStyle: NavStyle = NavStyle.Glass,
    val navContent: NavContent = NavContent.IconAndText,
    val liquidMode: LiquidMode = LiquidMode.Balanced,
    val swipeBack: Boolean = true,
    val uiScalePercent: Int = 100,
) {
    val customPalette: Boolean get() = paletteSource != PaletteSource.SYSTEM
}

internal data class ThemeChoice(
    val mode: ThemeMode,
    val dynamicColor: Boolean,
)

internal fun decodeNavStyle(
    storedStyle: String?,
    storedFloatingBlurEnabled: Boolean?,
    legacyBlurEnabled: Boolean?,
    legacyGlassEnabled: Boolean?,
): NavStyle {
    NavStyle.entries
        .firstOrNull { it.name == storedStyle }
        ?.let { return it }

    storedFloatingBlurEnabled?.let { enabled ->
        return if (enabled) NavStyle.Glass else NavStyle.Standard
    }

    val blurEnabled = legacyBlurEnabled ?: true
    if (!blurEnabled) return NavStyle.Standard

    return if (legacyGlassEnabled ?: true) {
        NavStyle.Glass
    } else {
        NavStyle.Blur
    }
}

internal fun decodeNavContent(
    storedContent: String?,
    default: NavContent = NavContent.IconOnly,
): NavContent =
    NavContent.entries
        .firstOrNull { it.name == storedContent }
        ?: default

internal fun decodeLiquidMode(storedMode: String?): LiquidMode =
    if (storedMode == "Default" || storedMode == "Blur") LiquidMode.Balanced
    else LiquidMode.entries.firstOrNull { it.stored == storedMode } ?: LiquidMode.Balanced

internal fun uiScalePercent(value: Int?): Int = (value ?: 100).coerceIn(80, 110)

internal fun decodeTheme(
    storedMode: String?,
    storedDynamicColorEnabled: Boolean?,
): ThemeChoice {
    val legacyDynamic = storedMode == LEGACY_DYNAMIC_THEME_MODE
    val mode =
        ThemeMode.entries.firstOrNull { it.name == storedMode }
            ?: ThemeMode.System
    return ThemeChoice(
        mode = mode,
        dynamicColor = storedDynamicColorEnabled ?: legacyDynamic,
    )
}

private val Context.appearanceStore: DataStore<Preferences> by preferencesDataStore(
    name = "appearance",
    produceMigrations = { listOf(AppearanceMigration) },
)

internal object AppearanceMigration : DataMigration<Preferences> {
    // DataStore runs this before reads and writes, and skips equal snapshots.
    override suspend fun shouldMigrate(currentData: Preferences): Boolean = true

    override suspend fun migrate(currentData: Preferences): Preferences =
        currentData.copy(::migrateAppearance)

    override suspend fun cleanUp() = Unit
}

private val uiStyleKey = stringPreferencesKey("ui_style")
private val topBarProgressiveBlurKey = booleanPreferencesKey("top_bar_progressive_blur")
private val navContentKey = stringPreferencesKey("floating_navigation_content")
private val legacyLiquidContentKey = stringPreferencesKey("floating_navigation_liquid_content")
private val navStyleKey = stringPreferencesKey("floating_navigation_style")
private val os4UpgradeKey = booleanPreferencesKey("ui_style_os4_upgrade_done")

internal fun migrateAppearance(prefs: MutablePreferences) {
    // Preserve the visible navigation choice, not the inactive style's remembered value.
    val content = when {
        prefs.asMap().isEmpty() -> NavContent.IconAndText
        prefs[navStyleKey] == NavStyle.Liquid.name -> decodeNavContent(
            prefs[legacyLiquidContentKey] ?: prefs[navContentKey],
            NavContent.IconAndText,
        )
        else -> decodeNavContent(prefs[navContentKey])
    }
    prefs[navContentKey] = content.name
    prefs.remove(legacyLiquidContentKey)
    prefs.remove(uiStyleKey)
    prefs.remove(os4UpgradeKey)

    if (prefs[themeKey] == LEGACY_DYNAMIC_THEME_MODE) {
        prefs[themeKey] = ThemeMode.System.name
        prefs[dynamicKey] = prefs[dynamicKey] ?: true
    }
    if (prefs[legacyNavBlurKey] != null || prefs[legacyBlurKey] != null || prefs[legacyGlassKey] != null) {
        prefs[navStyleKey] = readNavStyle(prefs).name
        prefs.remove(legacyNavBlurKey)
        prefs.remove(legacyBlurKey)
        prefs.remove(legacyGlassKey)
    }
}

private val themeKey = stringPreferencesKey("theme_mode")
private val dynamicKey = booleanPreferencesKey("dynamic_color_enabled")
private val customPaletteKey = booleanPreferencesKey("custom_palette_enabled")
private val presetSeedEnabledKey = booleanPreferencesKey("palette_preset_seed_enabled")
private val paletteSeedKey = stringPreferencesKey("palette_preset_seed")
private val colorSpecKey = stringPreferencesKey("theme_color_spec")
private val paletteStyleKey = stringPreferencesKey("theme_palette_style")
private val legacyBlurKey = booleanPreferencesKey("blur_enabled")
private val legacyGlassKey = booleanPreferencesKey("glass_bottom_bar_enabled")
private val navEnabledKey = booleanPreferencesKey("floating_navigation_bar_enabled")
private val navTouchExtensionKey = booleanPreferencesKey("floating_navigation_touch_extension")
private val liquidModeKey = stringPreferencesKey("floating_navigation_liquid_mode")
private val legacyNavBlurKey = booleanPreferencesKey("floating_navigation_blur_enabled")
private val swipeBackKey = booleanPreferencesKey("swipe_back_enabled")
private val uiScaleKey = intPreferencesKey("ui_scale_percent")

private fun readNavStyle(prefs: Preferences): NavStyle =
    decodeNavStyle(
        storedStyle = prefs[navStyleKey],
        storedFloatingBlurEnabled = prefs[legacyNavBlurKey],
        legacyBlurEnabled = prefs[legacyBlurKey],
        legacyGlassEnabled = prefs[legacyGlassKey],
    )

/** Decode the persisted snapshot without running migrations or writing preferences. */
internal fun readAppearance(prefs: Preferences): Appearance {
    val theme =
        decodeTheme(
            storedMode = prefs[themeKey],
            storedDynamicColorEnabled = prefs[dynamicKey],
        )
    val colorSpec = decodeColorSpec(prefs[colorSpecKey])
    return Appearance(
        theme = theme.mode,
        topBarProgressiveBlur = prefs[topBarProgressiveBlurKey] ?: true,
        dynamicColor = theme.dynamicColor,
        paletteSource = paletteSource(
            decodeCustomPalette(prefs[customPaletteKey], colorSpec),
            prefs[presetSeedEnabledKey] ?: false,
        ),
        paletteSeedPreset = decodePaletteSeedPreset(prefs[paletteSeedKey]),
        colorSpec = colorSpec ?: ThemeColorSpec.Spec2021,
        paletteStyle = decodePalette(prefs[paletteStyleKey]),
        navEnabled = prefs[navEnabledKey] ?: true,
        navTouchExtension = prefs[navTouchExtensionKey] ?: true,
        navStyle = readNavStyle(prefs),
        navContent = decodeNavContent(prefs[navContentKey]),
        liquidMode = decodeLiquidMode(prefs[liquidModeKey]),
        swipeBack = prefs[swipeBackKey] ?: true,
        uiScalePercent = uiScalePercent(prefs[uiScaleKey]),
    )
}

internal class AppearanceRepo(context: Context) {
    private val store = context.applicationContext.appearanceStore

    val settings: Flow<Appearance> = store.data
        .catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map(::readAppearance)

    suspend fun setTopBarProgressiveBlur(enabled: Boolean) {
        store.edit { prefs -> prefs[topBarProgressiveBlurKey] = enabled }
    }

    suspend fun setTheme(mode: ThemeMode) {
        store.edit { prefs ->
            prefs[themeKey] = mode.name
        }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        store.edit { prefs ->
            prefs[dynamicKey] = enabled
        }
    }

    suspend fun setPaletteSource(source: PaletteSource) {
        store.edit { prefs ->
            prefs[customPaletteKey] = source != PaletteSource.SYSTEM
            prefs[presetSeedEnabledKey] = source == PaletteSource.PRESET
        }
    }

    suspend fun setPaletteSeedPreset(preset: PaletteSeedPreset) {
        store.edit { prefs -> prefs[paletteSeedKey] = preset.name }
    }

    suspend fun setColorSpec(spec: ThemeColorSpec) {
        store.edit { prefs -> prefs[colorSpecKey] = spec.name }
    }

    suspend fun setPaletteStyle(style: ThemePaletteStyle) {
        store.edit { prefs -> prefs[paletteStyleKey] = style.name }
    }

    suspend fun setNavEnabled(enabled: Boolean) {
        store.edit { prefs ->
            prefs[navEnabledKey] = enabled
        }
    }

    suspend fun setNavTouchExtension(enabled: Boolean) {
        store.edit { prefs -> prefs[navTouchExtensionKey] = enabled }
    }

    suspend fun setNavStyle(style: NavStyle) {
        store.edit { prefs ->
            prefs[navStyleKey] = style.name
        }
    }

    suspend fun setNavContent(content: NavContent) {
        store.edit { prefs -> prefs[navContentKey] = content.name }
    }

    suspend fun setLiquidMode(mode: LiquidMode) {
        store.edit { prefs ->
            prefs[liquidModeKey] = mode.stored
        }
    }

    suspend fun setSwipeBack(enabled: Boolean) {
        store.edit { prefs ->
            prefs[swipeBackKey] = enabled
        }
    }

    suspend fun setUiScalePercent(value: Int) {
        store.edit { prefs ->
            prefs[uiScaleKey] = uiScalePercent(value)
        }
    }


}

private const val LEGACY_DYNAMIC_THEME_MODE = "Dynamic"
