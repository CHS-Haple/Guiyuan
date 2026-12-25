package com.chaners.guiyuan.ui.screens

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.CpuOutcome
import com.chaners.guiyuan.system.ModuleActivityOutcome
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.measuredWindowOverlap

@Composable
internal fun RoundEnvironmentRows(round: PerformanceRound) {
    val unavailable = stringResource(R.string.performance_unavailable)
    RoundConditionStatusRows(round)
    RoundConditionValueRows(round, unavailable)
    DetailValueRow(
        titleRes = R.string.performance_window_overlap,
        value = measuredWindowOverlap(
            (round.outcome as? CpuOutcome.Measured)?.value,
            (round.activity as? ModuleActivityOutcome.Measured)?.value?.summary,
        )?.let { stringResource(R.string.performance_milliseconds, it) } ?: unavailable,
    )
}

@Composable
private fun RoundConditionStatusRows(round: PerformanceRound) {
    val config = when (round.configMatched) {
        true -> R.string.performance_endpoints_match
        false -> R.string.performance_config_changed
        null -> R.string.performance_unavailable
    }
    DetailSummaryRow(
        titleRes = R.string.performance_app_config,
        summary = stringResource(config),
    )
    val endpointStatus = when (round.endpointConditionsMatched) {
        false -> R.string.performance_endpoints_changed
        true -> R.string.performance_endpoints_match
        null -> R.string.performance_environment_unverified
    }
    DetailSummaryRow(
        titleRes = R.string.performance_environment_title,
        summary = stringResource(endpointStatus),
    )
    round.observedEnvironmentChanges?.let { changes ->
        DetailSummaryRow(
            titleRes = R.string.performance_observed_environment_changes,
            summary = if (changes.isEmpty()) stringResource(R.string.performance_no_observed_environment_changes)
            else changes.map { change -> stringResource(change.summaryRes()) }.joinToString("\n"),
        )
    }
}

@Composable
private fun RoundConditionValueRows(round: PerformanceRound, unavailable: String) {
    val before = round.before
    val after = round.after
    DetailSummaryRow(
        titleRes = R.string.performance_battery_temperature,
        summary = detailValuePair(
            before?.temperatureTenths?.let { stringResource(R.string.performance_temperature_value, it / 10.0) } ?: unavailable,
            after?.temperatureTenths?.let { stringResource(R.string.performance_temperature_value, it / 10.0) } ?: unavailable,
        ),
    )
    DetailSummaryRow(
        titleRes = R.string.performance_display_mode_refresh,
        summary = detailValuePair(
            before?.displayModeRefreshMilliHz?.let { stringResource(R.string.performance_refresh_value, it / 1000.0) } ?: unavailable,
            after?.displayModeRefreshMilliHz?.let { stringResource(R.string.performance_refresh_value, it / 1000.0) } ?: unavailable,
        ),
    )
    DetailSummaryRow(R.string.performance_env_charging, detailValuePair(
        environmentValue(before?.plugged?.let { if (it == 0) R.string.performance_env_not_charging else R.string.performance_env_external_power }),
        environmentValue(after?.plugged?.let { if (it == 0) R.string.performance_env_not_charging else R.string.performance_env_external_power }),
    ))
    DetailSummaryRow(R.string.performance_env_thermal, detailValuePair(
        thermalStatus(before?.thermalStatus), thermalStatus(after?.thermalStatus),
    ))
    DetailSummaryRow(R.string.performance_env_power_save, detailValuePair(
        booleanEnvironment(before?.powerSave), booleanEnvironment(after?.powerSave),
    ))
    DetailSummaryRow(R.string.performance_env_orientation, detailValuePair(
        orientation(before?.orientation), orientation(after?.orientation),
    ))
    DetailSummaryRow(R.string.performance_env_brightness_mode, detailValuePair(
        brightnessMode(before?.brightnessMode), brightnessMode(after?.brightnessMode),
    ))
    DetailSummaryRow(R.string.performance_env_brightness, detailValuePair(
        before?.brightness?.toString() ?: unavailable, after?.brightness?.toString() ?: unavailable,
    ))
}

@Composable
private fun environmentValue(@StringRes value: Int?): String = stringResource(value ?: R.string.performance_unavailable)

@Composable
private fun thermalStatus(value: Int?): String = environmentValue(when (value) {
    0 -> R.string.performance_env_thermal_none
    1 -> R.string.performance_env_thermal_light
    2 -> R.string.performance_env_thermal_moderate
    3 -> R.string.performance_env_thermal_severe
    4 -> R.string.performance_env_thermal_critical
    5 -> R.string.performance_env_thermal_emergency
    6 -> R.string.performance_env_thermal_shutdown
    else -> null
})

@Composable
private fun booleanEnvironment(value: Boolean?): String = environmentValue(when (value) {
    true -> R.string.performance_env_on
    false -> R.string.performance_env_off
    null -> null
})

@Composable
private fun orientation(value: Int?): String = environmentValue(when (value) {
    1 -> R.string.performance_env_portrait
    2 -> R.string.performance_env_landscape
    else -> null
})

@Composable
private fun brightnessMode(value: Int?): String = environmentValue(when (value) {
    0 -> R.string.performance_env_manual_brightness
    1 -> R.string.performance_env_auto_brightness
    else -> null
})
