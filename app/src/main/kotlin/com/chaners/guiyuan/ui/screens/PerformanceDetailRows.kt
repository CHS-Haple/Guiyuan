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
import com.chaners.guiyuan.system.measuredWindowOverlap
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun CcVisibilityRow(activity: ModuleActivityOutcome) {
    val evidence = (activity as? ModuleActivityOutcome.Measured)?.value?.summary?.ccVisibility
    BasicComponent(
        title = stringResource(R.string.performance_cc_visibility),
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
    BasicComponent(title = stringResource(R.string.performance_app_config), summary = stringResource(config))
    val endpointStatus = when (round.endpointConditionsMatched) {
        false -> R.string.performance_endpoints_changed
        true -> R.string.performance_endpoints_match
        null -> R.string.performance_environment_unverified
    }
    BasicComponent(
        title = stringResource(R.string.performance_environment_title),
        summary = stringResource(endpointStatus),
    )
    BasicComponent(
        title = stringResource(R.string.performance_battery_temperature),
        summary = pair(
            before?.temperatureTenths?.let { stringResource(R.string.performance_temperature_value, it / 10.0) } ?: unavailable,
            after?.temperatureTenths?.let { stringResource(R.string.performance_temperature_value, it / 10.0) } ?: unavailable,
        ),
    )
    DetailValueRow(
        title = stringResource(R.string.performance_window_overlap),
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
            title = stringResource(R.string.performance_cpu_failed),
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
            title = stringResource(R.string.performance_activity_unavailable),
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
                    title = stringResource(R.string.performance_activity_runtime),
                    summary = sample.runtimeBuild,
                )
            }
            DetailValueRow(
                title = stringResource(R.string.performance_activity_window),
                value = stringResource(
                    R.string.performance_milliseconds,
                    sample.summary.observedUntilElapsedMs - sample.summary.observedFromElapsedMs,
                ),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_evaluations),
                summary = activityCount(summary.modelEvaluations, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_model_changes),
                summary = activityCount(summary.modelChanges, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_redraws),
                summary = activityCount(summary.redrawRequests, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
            BasicComponent(
                title = stringResource(R.string.performance_activity_draws),
                summary = activityCount(summary.completedDraws, summary.observedFromElapsedMs, summary.observedUntilElapsedMs),
            )
        }
    }
}

@Composable
private fun CpuResultRows(value: CpuMeasurement) {
    val unavailable = stringResource(R.string.performance_unavailable)
    DetailValueRow(
        title = stringResource(R.string.performance_cpu_time),
        value = value.processCpuMs?.let { stringResource(R.string.performance_milliseconds, it) } ?: unavailable,
    )
    DetailValueRow(
        title = stringResource(R.string.performance_cpu_equivalent),
        value = value.coreEquivalentPercent?.let(::formatPercent) ?: unavailable,
    )
    DetailValueRow(
        title = stringResource(R.string.performance_cpu_share),
        value = formatPercent(value.cpuSharePercent),
    )
    BasicComponent(
        title = stringResource(R.string.performance_rss),
        summary = memoryPair(value.rssBeforeBytes, value.rssAfterBytes, unavailable),
    )
    DetailValueRow(
        title = stringResource(R.string.performance_threads),
        value = pair(value.threadsBefore?.toString() ?: unavailable, value.threadsAfter?.toString() ?: unavailable),
    )
    BasicComponent(
        title = stringResource(R.string.performance_actual_window),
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
private fun DetailValueRow(title: String, value: String) {
    BasicComponent(
        title = title,
        endActions = {
            Text(value, style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary, textAlign = TextAlign.End)
        },
    )
}
