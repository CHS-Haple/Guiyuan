package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.ComparisonMetric
import com.chaners.guiyuan.system.ComparisonStatus
import com.chaners.guiyuan.system.ComparisonValue
import com.chaners.guiyuan.system.PerformanceHistoryComparison
import com.chaners.guiyuan.system.PerformanceResultSnapshot
import com.chaners.guiyuan.ui.components.UiOverlayBottomSheet
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PerformanceComparisonSheet(
    overlay: HistoryOverlay<PerformanceHistoryComparison>,
    comparison: PerformanceHistoryComparison,
) {
    val scroll = rememberScrollState()
    UiOverlayBottomSheet(
        show = overlay.visible,
        modifier = Modifier.fillMaxHeight(0.85f),
        title = stringResource(R.string.performance_compare),
        backgroundColor = MiuixTheme.colorScheme.surface,
        progressiveBlur = true,
        scrollOffset = { scroll.value.toFloat() },
        onDismissRequest = overlay::dismiss,
        onDismissFinished = overlay::finishDismiss,
        startAction = { progressive -> PerformanceDetailClose(progressive, overlay::dismiss) },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxWidth().fillMaxHeight().verticalScroll(scroll).padding(padding)
                .padding(horizontal = BottomSheetDefaults.insideMargin.width).navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ComparisonIdentityCard(comparison)
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                comparison.values.forEach { ComparisonMetricRow(it, comparison.status == ComparisonStatus.RECORDED_CONDITIONS_MATCH) }
            }
            CheckNote(stringResource(R.string.performance_compare_scope))
        }
    }
}

@Composable
private fun ComparisonIdentityCard(comparison: PerformanceHistoryComparison) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        BasicComponent(
            title = stringResource(comparison.status.titleRes()),
            startAction = {
                SemanticLeadingIcon(
                    if (comparison.status == ComparisonStatus.RECORDED_CONDITIONS_MATCH) R.drawable.ic_material_symbol_fact_check
                    else R.drawable.ic_material_symbol_info,
                )
            },
        )
        ComparisonRecordRow(R.string.performance_compare_earlier, comparison.earlier)
        ComparisonRecordRow(R.string.performance_compare_later, comparison.later)
    }
}

@Composable
private fun ComparisonRecordRow(titleRes: Int, record: PerformanceResultSnapshot) {
    val context = record.reportContext
    val version = context?.appIdentity?.let { fullAppVersion(it.version, it.build) }
        ?: stringResource(R.string.performance_unavailable)
    DetailSummaryRow(
        titleRes = titleRes,
        summary = stringResource(
            R.string.performance_compare_identity, record.state.plan.taskSummary(),
            version, performanceTimestamp(context?.startedAt),
        ),
    )
}

@Composable
private fun ComparisonMetricRow(value: ComparisonValue, canCompare: Boolean) {
    val earlier = comparisonValue(value.metric, value.earlier)
    val later = comparisonValue(value.metric, value.later)
    val pair = stringResource(R.string.performance_before_after, earlier, later)
    val relative = if (canCompare) value.relativeChange() else null
    DetailSummaryRow(
        titleRes = value.metric.titleRes(),
        summary = if (relative == null) pair else stringResource(R.string.performance_compare_change, pair, relative),
    )
}

@Composable
private fun comparisonValue(metric: ComparisonMetric, value: Double?): String {
    if (value == null) return stringResource(R.string.performance_unavailable)
    return when (metric) {
        ComparisonMetric.CPU -> formatPercent(value)
        ComparisonMetric.MODEL_MEAN_MS, ComparisonMetric.DRAW_MEAN_MS ->
            stringResource(R.string.performance_compare_ms, value)
        else -> stringResource(R.string.performance_compare_rate, value)
    }
}

private fun ComparisonMetric.titleRes(): Int = when (this) {
    ComparisonMetric.CPU -> R.string.performance_cpu_equivalent
    ComparisonMetric.MODEL_EVALUATIONS -> R.string.performance_activity_evaluations
    ComparisonMetric.MODEL_CHANGES -> R.string.performance_activity_model_changes
    ComparisonMetric.REDRAW_REQUESTS -> R.string.performance_activity_redraws
    ComparisonMetric.COMPLETED_DRAWS -> R.string.performance_activity_draws
    ComparisonMetric.MODEL_MEAN_MS -> R.string.performance_model_timing
    ComparisonMetric.DRAW_MEAN_MS -> R.string.performance_draw_timing
}

private fun ComparisonStatus.titleRes(): Int = when (this) {
    ComparisonStatus.RECORDED_CONDITIONS_MATCH -> R.string.performance_compare_matched
    ComparisonStatus.INCOMPLETE -> R.string.performance_compare_incomplete
    ComparisonStatus.PROTOCOL_DIFFERS -> R.string.performance_compare_protocol
    ComparisonStatus.DEVICE_UNVERIFIED -> R.string.performance_compare_device_unknown
    ComparisonStatus.DEVICE_DIFFERS -> R.string.performance_compare_device_differs
    ComparisonStatus.CONFIG_UNVERIFIED -> R.string.performance_compare_config_unknown
    ComparisonStatus.CONFIG_DIFFERS -> R.string.performance_compare_config_differs
    ComparisonStatus.ENVIRONMENT_UNVERIFIED -> R.string.performance_compare_environment_unknown
    ComparisonStatus.ENVIRONMENT_DIFFERS -> R.string.performance_compare_environment_differs
    ComparisonStatus.WORKLOAD_UNVERIFIED -> R.string.performance_compare_workload_unknown
}
