package com.chaners.guiyuan.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.CpuFailure
import com.chaners.guiyuan.system.CpuMeasurement
import com.chaners.guiyuan.system.CpuOutcome
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PerformanceFinishedOutcome(outcome: CpuOutcome) {
    when (outcome) {
        is CpuOutcome.Measured -> CpuResultRows(outcome.value)
        is CpuOutcome.Unavailable -> DetailSummaryRow(
            titleRes = R.string.performance_cpu_failed,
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
        titleRes = R.string.performance_cpu_time,
        value = value.processCpuMs?.let { stringResource(R.string.performance_milliseconds, it) } ?: unavailable,
    )
    DetailValueRow(
        titleRes = R.string.performance_cpu_equivalent,
        value = value.coreEquivalentPercent?.let(::formatPercent) ?: unavailable,
    )
    DetailValueRow(
        titleRes = R.string.performance_cpu_share,
        value = formatPercent(value.cpuSharePercent),
    )
    MemoryMetricBlock(value)
    DetailValueRow(
        titleRes = R.string.performance_threads,
        value = detailValuePair(value.threadsBefore?.toString() ?: unavailable, value.threadsAfter?.toString() ?: unavailable),
    )
    MetricBlock(R.string.performance_actual_window) {
        MetricPairs(listOf(
            R.string.performance_metric_duration to stringResource(R.string.performance_milliseconds, value.elapsedMs),
            R.string.performance_metric_endpoint_read to stringResource(R.string.performance_milliseconds, value.readUncertaintyMs),
        ))
    }
}

internal fun formatPercent(value: Double): String = String.format(Locale.getDefault(), "%.2f%%", value)

@Composable
internal fun MemoryMetricBlock(value: CpuMeasurement) {
    val unavailable = stringResource(R.string.performance_unavailable)
    val before = value.rssBeforeBytes
    val after = value.rssAfterBytes
    MetricBlock(R.string.performance_rss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetricGrid(listOf(
                R.string.performance_metric_before to memoryValue(before, unavailable),
                R.string.performance_metric_after to memoryValue(after, unavailable),
            ), prominent = true)
            if (before != null && after != null) {
                MetricCaption(stringResource(R.string.performance_metric_memory_change,
                    stringResource(R.string.performance_metric_memory_delta, (after.toDouble() - before) / 1_048_576.0)))
            }
        }
    }
}

@Composable
private fun memoryValue(bytes: Long?, unavailable: String): String =
    bytes?.let { stringResource(R.string.performance_mebibytes, it / 1_048_576.0) } ?: unavailable

@Composable
internal fun detailValuePair(before: String, after: String): String =
    stringResource(R.string.performance_before_after, before, after)

/** Use native slots without demoting a value to secondary text on narrow layouts. */
@Composable
internal fun DetailValueRow(@StringRes titleRes: Int, value: String) {
    val title = stringResource(titleRes)
    val titleStyle = MiuixTheme.textStyles.headline1.copy(fontWeight = FontWeight.Medium)
    val titleWidth = metricValueWidth(listOf(title), titleStyle)
    val valueWidth = metricValueWidth(listOf(value), MiuixTheme.textStyles.body1)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // BasicComponent: 16dp side margins, 24dp icon and two 8dp gaps.
        val available = maxWidth - 72.dp
        if (titleWidth + valueWidth <= available && valueWidth <= available * 0.6f) {
            BasicComponent(
                title = title,
                startAction = { SemanticLeadingIcon(performanceDetailIcon(titleRes)) },
                endActions = {
                    Text(value, style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onBackground, textAlign = TextAlign.End)
                },
            )
        } else {
            BasicComponent(startAction = { SemanticLeadingIcon(performanceDetailIcon(titleRes)) }) {
                Text(title, style = titleStyle, color = MiuixTheme.colorScheme.onBackground)
                Text(value, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onBackground)
            }
        }
    }
}
