package com.chaners.guiyuan.settings

import android.content.SharedPreferences

/** Values mirrored from app-owned settings; contains no service or editor lifecycle. */
internal data class RuntimeSnapshot(
    val settingsEntry: Int,
    val settingsIcon: Int,
    val level: String,
    val feature: FeatureCfg,
    val changedAtNs: Long,
    val visual: VisualCfg,
)

internal fun readRuntimeSnapshot(
    settingsPrefs: SharedPreferences,
    diagPrefs: SharedPreferences,
    featurePrefs: SharedPreferences,
    visualPrefs: SharedPreferences,
): RuntimeSnapshot =
    RuntimeSnapshot(
        settingsEntry = settingsPrefs.getInt(SETTINGS_ENTRY_KEY, 0),
        settingsIcon = settingsPrefs.getInt(SETTINGS_ENTRY_ICON_KEY, 0),
        level =
            diagPrefs.getString(
                DIAG_LEVEL_KEY,
                DiagLevel.General.name,
            ) ?: DiagLevel.General.name,
        feature = featurePrefs.readFeatureCfg(),
        changedAtNs = featurePrefs.getLong(FEATURE_CHANGED_AT_NS_KEY, 0L),
        visual = visualPrefs.readVisualCfg(),
    )

/** Stage the whole runtime payload in the caller's existing editor transaction. */
internal fun SharedPreferences.Editor.putRuntimeSnapshot(
    snapshot: RuntimeSnapshot,
    fontAxisRequestId: Long,
): SharedPreferences.Editor =
    this
        .putInt(SETTINGS_ENTRY_KEY, snapshot.settingsEntry)
        .putInt(SETTINGS_ENTRY_ICON_KEY, snapshot.settingsIcon)
        .putString(DIAG_LEVEL_KEY, snapshot.level)
        .putBoolean(FEATURE_ENABLED_KEY, snapshot.feature.enabled)
        .putBoolean(FEATURE_KEYGUARD_KEY, snapshot.feature.keyguard)
        .putBoolean(FEATURE_AOD_KEY, snapshot.feature.aod)
        .putInt(LOW_BATTERY_THRESHOLD_KEY, snapshot.feature.lowBatteryThreshold)
        .putLong(FEATURE_CHANGED_AT_NS_KEY, snapshot.changedAtNs)
        .putLong(NativeFontAxis.REQUEST_KEY, fontAxisRequestId)
        .putVisualCfg(snapshot.visual)
