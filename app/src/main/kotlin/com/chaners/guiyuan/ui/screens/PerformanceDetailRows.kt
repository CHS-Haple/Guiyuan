package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.CpuFailure
import com.chaners.guiyuan.system.CpuMeasurement
import com.chaners.guiyuan.system.CpuOutcome
import com.chaners.guiyuan.system.ModuleActivityFailure
import com.chaners.guiyuan.system.ModuleActivityOutcome
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.activityRate
import com.chaners.guiyuan.system.activityRelationships
import com.chaners.guiyuan.system.measuredWindowOverlap
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun CcVisibilityRow(activity: ModuleActivityOutcome) {
    val evidence = (activity as? ModuleActivityOutcome.Measured)?.value?.summary?.ccVisibility
    BasicComponent(
        title = stringResource(R.string.performance_cc_visibility), startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_display_settings) },
        summary = if (evidence == null) stringResource(R.string.performance_cc_visibility_unavailable)
        else stringResource(R.string.performance_cc_visibility_value, evidence.visibleHiddenPairs, evidence.receipts),
    )
}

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
internal fun ModuleActivityRows(outcome: ModuleActivityOutcome, showRuntimeBuild: Boolean = true, installedBuild: String? = null) {
    when (outcome) {
        is ModuleActivityOutcome.Unavailable -> BasicComponent(
            title = stringResource(R.string.performance_activity_unavailable), startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_info) },
            summary = stringResource(
                when (outcome.reason) {
                    ModuleActivityFailure.SERVICE_UNAVAILABLE -> R.string.performance_activity_service_unavailable
                    ModuleActivityFailure.LOG_CAPTURE_FAILED -> R.string.performance_activity_log_failed
                    ModuleActivityFailure.LOG_OUTPUT_TRUNCATED -> R.string.performance_activity_log_truncated
                    ModuleActivityFailure.RESULT_NOT_OBSERVED -> R.string.performance_activity_no_evidence
                },
            ),
        )
        is ModuleActivityOutcome.Measured -> {
            val sample = outcome.value
            val summary = sample.summary
            if (showRuntimeBuild && sample.runtimeBuild != installedBuild) {
                BasicComponent(
                    title = stringResource(R.string.performance_activity_runtime), startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_extension) },
                    summary = sample.runtimeBuild,
                )
            }
            DetailValueRow(
                title = stringResource(R.string.performance_activity_window), iconRes = R.drawable.ic_material_symbol_timer,
                value = stringResource(
                    R.string.performance_milliseconds,
                    sample.summary.observedUntilElapsedMs - sample.summary.observedFromElapsedMs,
                ),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_evaluations), startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_account_tree) },
                summary = activityCount(summary.modelEvaluations, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_model_changes), startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_swap_horiz) },
                summary = activityCount(summary.modelChanges, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_redraws), startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_restart_alt) },
                summary = activityCount(summary.redrawRequests, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_draws), startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_format_paint) },
                summary = activityCount(summary.completedDraws, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            ActivityRelationshipRows(summary)
            ActivityPathTimingRows(summary)
        }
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

@Composable
private fun activityCount(count: Long, start: Long, end: Long): String {
    val rate = activityRate(count, start, end) ?: return count.toString()
    return stringResource(R.string.performance_activity_count_rate, count, rate)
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
private fun DetailValueRow(title: String, value: String, iconRes: Int) {
    BasicComponent(
        title = title,
        startAction = { SemanticLeadingIcon(iconRes) },
        endActions = {
            Text(value, style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary, textAlign = TextAlign.End)
        },
    )
}

@Composable
private fun ActivityRelationshipRows(summary: com.chaners.guiyuan.performance.ActivitySummary) {
    val ratios = activityRelationships(summary)
    val unavailable = stringResource(R.string.performance_unavailable)
    DetailValueRow(
        title = stringResource(R.string.performance_activity_model_change_ratio),
        iconRes = R.drawable.ic_material_symbol_swap_horiz,
        value = ratios.modelChangePercent?.let(::formatPercent) ?: unavailable,
    )
    DetailValueRow(
        title = stringResource(R.string.performance_activity_draw_request_ratio),
        iconRes = R.drawable.ic_material_symbol_format_paint,
        value = ratios.drawsPerRequest?.let { stringResource(R.string.performance_activity_draw_request_value, it) } ?: unavailable,
    )
    CheckNote(stringResource(R.string.performance_activity_ratio_note))
}

@Composable
private fun ActivityPathTimingRows(summary: com.chaners.guiyuan.performance.ActivitySummary) {
    ActivityPathTimingRow(R.string.performance_model_timing, summary.modelTiming)
    ActivityPathTimingRow(R.string.performance_draw_timing, summary.drawTiming)
    CheckNote(stringResource(R.string.performance_timing_scope_note))
}

@Composable
private fun ActivityPathTimingRow(titleRes: Int, timing: com.chaners.guiyuan.performance.ActivityPathTiming?) {
    val value = when {
        timing == null -> stringResource(R.string.performance_unavailable)
        timing.samples == 0L -> stringResource(R.string.performance_timing_no_samples)
        else -> stringResource(
            R.string.performance_timing_value,
            timing.samples, timing.totalNs / 1_000_000.0, requireNotNull(timing.meanNs) / 1_000_000.0, timing.maxNs / 1_000_000.0,
        )
    }
    BasicComponent(
        title = stringResource(titleRes),
        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_timer) },
        summary = value,
    )
}
