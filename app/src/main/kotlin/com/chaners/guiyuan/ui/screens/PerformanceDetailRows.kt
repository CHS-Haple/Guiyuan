package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.CpuFailure
import com.chaners.guiyuan.system.CpuMeasurement
import com.chaners.guiyuan.system.CpuOutcome
import com.chaners.guiyuan.system.ModuleActivityOutcome
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.measuredWindowOverlap
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun RoundEnvironmentRows(round: PerformanceRound) {
    val unavailable = stringResource(R.string.performance_unavailable)
    val before = round.before
    val after = round.after
    val config = when (round.configMatched) {
        true -> R.string.performance_endpoints_match
        false -> R.string.performance_environment_changed
        null -> R.string.performance_unavailable
    }
    BasicComponent(title = stringResource(R.string.performance_app_config), startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_settings) }, summary = stringResource(config))
    val endpointStatus = when (round.endpointConditionsMatched) {
        false -> R.string.performance_endpoints_changed
        true -> R.string.performance_endpoints_match
        null -> R.string.performance_environment_unverified
    }
    BasicComponent(
        title = stringResource(R.string.performance_environment_title), startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_fact_check) },
        summary = stringResource(endpointStatus),
    )
    BasicComponent(
        title = stringResource(R.string.performance_battery_temperature), startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_battery_5_bar) },
        summary = pair(
            before?.temperatureTenths?.let { stringResource(R.string.performance_temperature_value, it / 10.0) } ?: unavailable,
            after?.temperatureTenths?.let { stringResource(R.string.performance_temperature_value, it / 10.0) } ?: unavailable,
        ),
    )
    DetailValueRow(
        title = stringResource(R.string.performance_window_overlap), iconRes = R.drawable.ic_material_symbol_timer,
        value = measuredWindowOverlap(
            (round.outcome as? CpuOutcome.Measured)?.value,
            (round.activity as? ModuleActivityOutcome.Measured)?.value?.summary,
        )?.let { stringResource(R.string.performance_milliseconds, it) } ?: unavailable,
    )
}

@Composable
internal fun PerformanceFinishedOutcome(outcome: CpuOutcome) {
    when (outcome) {
        is CpuOutcome.Measured -> CpuResultRows(outcome.value)
        is CpuOutcome.Unavailable -> BasicComponent(
            title = stringResource(R.string.performance_cpu_failed), startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_info) },
            summary = stringResource(
                when (outcome.reason) {
                    CpuFailure.READ_UNAVAILABLE -> R.string.performance_cpu_read_failed
                    CpuFailure.PROCESS_RESTARTED -> R.string.performance_cpu_restarted
                    CpuFailure.INVALID_COUNTERS -> R.string.performance_cpu_invalid
                    CpuFailure.TIMING_UNCERTAIN -> R.string.performance_timing_uncertain
                },
            ),
        )
    }
}

@Composable
private fun CpuResultRows(value: CpuMeasurement) {
    val unavailable = stringResource(R.string.performance_unavailable)
    DetailValueRow(
        title = stringResource(R.string.performance_cpu_time), iconRes = R.drawable.ic_material_symbol_timer,
        value = value.processCpuMs?.let { stringResource(R.string.performance_milliseconds, it) } ?: unavailable,
    )
    DetailValueRow(
        title = stringResource(R.string.performance_cpu_equivalent), iconRes = R.drawable.ic_material_symbol_speed,
        value = value.coreEquivalentPercent?.let(::formatPercent) ?: unavailable,
    )
    DetailValueRow(
        title = stringResource(R.string.performance_cpu_share), iconRes = R.drawable.ic_material_symbol_donut_large,
        value = formatPercent(value.cpuSharePercent),
    )
    BasicComponent(
        title = stringResource(R.string.performance_rss), startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_deployed_code) },
        summary = memoryPair(value.rssBeforeBytes, value.rssAfterBytes, unavailable),
    )
    DetailValueRow(
        title = stringResource(R.string.performance_threads), iconRes = R.drawable.ic_material_symbol_account_tree,
        value = pair(value.threadsBefore?.toString() ?: unavailable, value.threadsAfter?.toString() ?: unavailable),
    )
    BasicComponent(
        title = stringResource(R.string.performance_actual_window), startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_timer) },
        summary = stringResource(R.string.performance_window_value, value.elapsedMs, value.readUncertaintyMs),
    )
}

internal fun formatPercent(value: Double): String = String.format(Locale.getDefault(), "%.2f%%", value)

@Composable
private fun memoryPair(before: Long?, after: Long?, unavailable: String): String =
    pair(
        before?.let { stringResource(R.string.performance_mebibytes, it / 1_048_576.0) } ?: unavailable,
        after?.let { stringResource(R.string.performance_mebibytes, it / 1_048_576.0) } ?: unavailable,
    )

@Composable
private fun pair(before: String, after: String): String =
    stringResource(R.string.performance_before_after, before, after)

/** Short values use the native end slot; longer evidence remains a wrapping summary. */
@Composable
internal fun DetailValueRow(title: String, value: String, iconRes: Int) {
    BasicComponent(
        title = title,
        startAction = { SemanticLeadingIcon(iconRes) },
        endActions = {
            Text(value, style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary, textAlign = TextAlign.End)
        },
    )
}
