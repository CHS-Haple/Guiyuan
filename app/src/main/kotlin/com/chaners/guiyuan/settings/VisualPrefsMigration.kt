package com.chaners.guiyuan.settings

import android.content.SharedPreferences

private fun SharedPreferences.activeDualBank(): Boolean =
    dualSignalEnabled() && getBoolean(DUAL_PROFILES_INITIALIZED_KEY, false)

private fun SharedPreferences.legacyDotStyles(
    layout: ContentLayout,
    activeDual: Boolean,
): Pair<SignalDotArrangement, SignalDotArrangement> {
    fun oldKey(key: String): String = visualModeKey(activeDual, visualProfileKey(layout, key))
    val dualStyle = getString(oldKey(DUAL_ROW_DOT_ARRANGEMENT_KEY), null)
        ?.let(SignalDotArrangement::fromPersisted)
        ?: getString(visualModeKey(activeDual, LEGACY_DUAL_DOT_STYLE_KEY), null)
            ?.let(SignalDotArrangement::fromPersisted)
        ?: SignalDotArrangement.BOTH_SIDES
    val singleKey = oldKey(SINGLE_ROW_DOT_STYLE_KEY)
    val singleStyle = if (contains(singleKey)) {
        SignalDotArrangement.fromPersisted(getString(singleKey, null))
    } else if (getBoolean(oldKey(LEGACY_HORIZONTAL_LOWER_SINGLE_ROW_KEY), false) &&
        dualStyle == SignalDotArrangement.HORIZONTAL) {
        SignalDotArrangement.HORIZONTAL
    } else SignalDotArrangement.CURVED
    return dualStyle to singleStyle
}

// Convert the retired lower-row switch using its old effective behavior.
// A single-row choice is shared across SIM modes within each content layout.
internal fun migrateSignalDotArrangements(
    prefs: SharedPreferences,
    sharedEditor: SharedPreferences.Editor? = null,
) {
    if (prefs.getInt(DOT_ARRANGEMENT_SCHEMA_KEY, 0) >= 4) return
    val activeDual = prefs.activeDualBank()
    val editor = sharedEditor ?: prefs.edit()
    for (layout in ContentLayout.entries) {
        val (dualStyle, singleStyle) = prefs.legacyDotStyles(layout, activeDual)
        editor.putString(visualProfileKey(layout, DUAL_ROW_DOT_ARRANGEMENT_KEY), dualStyle.persistedValue)
            .putString(visualProfileKey(layout, SINGLE_ROW_DOT_STYLE_KEY), singleStyle.persistedValue)
        listOf(false, true).forEach { dual ->
            editor.remove(visualModeKey(dual, visualProfileKey(layout, LEGACY_HORIZONTAL_LOWER_SINGLE_ROW_KEY)))
        }
    }
    listOf(false, true).forEach { dual ->
        editor.remove(visualModeKey(dual, LEGACY_DUAL_DOT_STYLE_KEY))
    }
    editor.remove(DUAL_ROW_DOT_ARRANGEMENT_KEY)
        .remove(LEGACY_HORIZONTAL_LOWER_SINGLE_ROW_KEY)
        .putInt(DOT_ARRANGEMENT_SCHEMA_KEY, 4)
    if (sharedEditor == null) {
        check(editor.commit()) { "Could not commit dot arrangement migration" }
    }
}

// The retired opt-in-show switch cannot be inverted into a new opt-in-hide
// setting: false previously meant default-off, not an explicit hide request.
internal fun retireLegacyIdleActivityPref(prefs: SharedPreferences) {
    val retired = buildSet {
        add(LEGACY_SHOW_IDLE_ACTIVITY_KEY)
        for (layout in ContentLayout.entries) {
            val key = visualProfileKey(layout, LEGACY_SHOW_IDLE_ACTIVITY_KEY)
            add(key)
            add(visualModeKey(false, key))
            add(visualModeKey(true, key))
        }
    }
    val present = retired.filter(prefs::contains)
    if (present.isEmpty()) return
    val editor = prefs.edit()
    present.forEach(editor::remove)
    editor.apply()
}

private fun copyLegacyVisualValue(
    editor: SharedPreferences.Editor,
    canonical: String,
    key: String,
    value: Any,
) {
    when (value) {
        is Boolean -> editor.putBoolean(canonical, value)
        is Float -> editor.putFloat(canonical, value)
        is Int -> editor.putInt(canonical, value)
        is String -> editor.putString(canonical, value)
        else -> error("Unexpected saved visual preference type: $key")
    }
}

internal const val SHARED_LAYOUT_VISUAL_SCHEMA_KEY = "shared_layout_visual_schema"

internal fun migrateSharedLayoutVisuals(
    prefs: SharedPreferences,
    preserveMigratedSignalStyles: Boolean = false,
    sharedEditor: SharedPreferences.Editor? = null,
) {
    if (prefs.getInt(SHARED_LAYOUT_VISUAL_SCHEMA_KEY, 0) >= 1) return
    val activeDual = prefs.activeDualBank()
    val stored = prefs.all
    val editor = sharedEditor ?: prefs.edit()
    for (layout in ContentLayout.entries) {
        for (key in PROFILE_VISUAL_BASE_KEYS) {
            val canonical = visualProfileKey(layout, key)
            val previousDual = visualModeKey(true, canonical)
            // When the dot-style migration is staged in this same editor,
            // neither a missing dual bank nor a stale unscoped key may
            // overwrite its effective active-mode selection.
            val migratedStyle = preserveMigratedSignalStyles &&
                (key == DUAL_ROW_DOT_ARRANGEMENT_KEY || key == SINGLE_ROW_DOT_STYLE_KEY)
            // The retired dual bank wins when active. Otherwise a saved layout
            // value wins over the old unscoped single-mode value. Staged dot
            // styles must never be overwritten before the shared editor commits.
            val legacyValue = when {
                migratedStyle -> null
                activeDual -> stored[previousDual]
                stored.containsKey(canonical) -> null
                else -> stored[key]
            }
            if (legacyValue != null) {
                copyLegacyVisualValue(editor, canonical, key, legacyValue)
            } else if (activeDual && !migratedStyle) {
                // A missing active dual value meant the layout default, not a
                // stale single-mode value. Preserve staged dot styles above.
                editor.remove(canonical)
            }
            editor.remove(previousDual)
        }
    }
    PROFILE_VISUAL_BASE_KEYS.forEach { editor.remove(it) }
    editor.putBoolean(DUAL_PROFILES_INITIALIZED_KEY, true)
        .putInt(SHARED_LAYOUT_VISUAL_SCHEMA_KEY, 1)
    if (sharedEditor == null) {
        check(editor.commit()) { "Could not commit shared layout migration" }
    }
}

// Migrations must finish before the app mirrors its first runtime snapshot.
internal fun migrateVisualPrefsIfNeeded(preferences: SharedPreferences) {
    // A temporary engineering choice is not a production preference.
    if (preferences.contains(LEGACY_FONT_WEIGHT_TEST_MODE_KEY)) {
        check(preferences.edit().remove(LEGACY_FONT_WEIGHT_TEST_MODE_KEY).commit()) {
            "Could not retire temporary font weight preference"
        }
    }
    val migratingDotStyles = preferences.getInt(DOT_ARRANGEMENT_SCHEMA_KEY, 0) < 4
    val migratingSharedLayout = preferences.getInt(SHARED_LAYOUT_VISUAL_SCHEMA_KEY, 0) < 1
    if (migratingDotStyles && migratingSharedLayout) {
        // Both steps must become durable together: a restart between writes could
        // discard a newly migrated dot style while retiring the old SIM bank.
        val editor = preferences.edit()
        migrateSignalDotArrangements(preferences, editor)
        migrateSharedLayoutVisuals(preferences, preserveMigratedSignalStyles = true, sharedEditor = editor)
        // Include the new offset in this same durable migration transaction.
        migrateSignalDotOffset(preferences, sharedEditor = editor)
        check(editor.commit()) { "Could not commit visual preference migration" }
    } else {
        migrateSignalDotArrangements(preferences)
        migrateSharedLayoutVisuals(preferences)
        migrateSignalDotOffset(preferences)
    }
}

// Retire the two style-specific settings after both earlier visual migrations.
// A both-sides arrangement has no movable dots, so keep the single-row choice.
internal fun migrateSignalDotOffset(
    prefs: SharedPreferences,
    sharedEditor: SharedPreferences.Editor? = null,
) {
    if (prefs.getInt(SIGNAL_DOT_OFFSET_SCHEMA_KEY, 0) >= 1) return
    val currentDual = prefs.dualSignalEnabled()
    val legacyDual = sharedEditor != null && prefs.activeDualBank()
    val editor = sharedEditor ?: prefs.edit()
    ContentLayout.entries.forEach { layout ->
        val offset = if (sharedEditor != null) {
            // The staged styles and flattened bank are not visible until the shared commit.
            val (dualStyle, singleStyle) = prefs.legacyDotStyles(layout, legacyDual)
            prefs.readSignalDotOffset(currentDual, layout, legacyDual, dualStyle, singleStyle)
        } else {
            prefs.readVisualCfg(dual = currentDual, layoutOverride = layout).storedSignalDotOffsetY
        }
        editor.putFloat(
            visualProfileKey(layout, MOBILE_SIGNAL_DOT_OFFSET_Y_KEY),
            offset.normalizedNetworkOffset(),
        ).remove(visualProfileKey(layout, CURVED_SIGNAL_DOT_OFFSET_Y_KEY))
            .remove(visualProfileKey(layout, HORIZONTAL_SIGNAL_DOT_OFFSET_Y_KEY))
    }
    editor.putInt(SIGNAL_DOT_OFFSET_SCHEMA_KEY, 1)
    if (sharedEditor == null) {
        check(editor.commit()) { "Could not commit mobile signal dot offset migration" }
    }
}

// Reset visual choices without deleting user-created battery schemes.
internal fun resetVisualPreferences(
    preferences: SharedPreferences,
    schemes: BatteryColorSchemeLibrary,
) {
    val editor = preferences.edit().clear()
    // A reset creates a current-schema store. Without these markers, the
    // next startup may misinterpret newly saved shared values as legacy
    // single-bank preferences and discard them when dual mode is enabled.
    editor.putCurrentVisualSchema()
    writeBatterySchemeLibrary(
        editor,
        schemes.copy(activeSchemeKey = SCHEME_HYPEROS_KEY),
    )
    editor.apply()
}
