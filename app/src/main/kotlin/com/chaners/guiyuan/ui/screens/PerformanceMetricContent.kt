package com.chaners.guiyuan.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.performance.ActivityPathTiming
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** SemanticLeadingIcon (24dp) and upstream BasicComponent start gap (8dp). */
internal val PerformanceMetricStart = 32.dp

/** The native bottom slot shares its title's content column. */
@Composable
internal fun MetricBlock(@StringRes titleRes: Int, content: @Composable () -> Unit) {
    BasicComponent(
        title = stringResource(titleRes),
        startAction = { SemanticLeadingIcon(performanceDetailIcon(titleRes)) },
        bottomAction = { Column(Modifier.fillMaxWidth().padding(start = PerformanceMetricStart)) { content() } },
    )
}

@Composable
internal fun MetricPairs(values: List<Pair<Int, String>>) {
    val required = metricValueWidth(values.map { it.second }, MiuixTheme.textStyles.body1)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val inline = (maxWidth - 12.dp) / 2 >= required
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            values.forEach { (label, value) -> MetricPair(label, value, inline) }
        }
    }
}

@Composable
private fun MetricPair(label: Int, value: String, inline: Boolean) {
    if (inline) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(label), Modifier.weight(1f).alignByBaseline(), style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Text(value, Modifier.weight(1f).alignByBaseline(), style = MiuixTheme.textStyles.body1,
                textAlign = TextAlign.End)
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(label), style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Text(value, style = MiuixTheme.textStyles.body1)
        }
    }
}

@Composable
private fun metricValueWidth(values: List<String>, style: androidx.compose.ui.text.TextStyle): androidx.compose.ui.unit.Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return with(density) {
        values.maxOfOrNull { value ->
            measurer.measure(value, style = style, softWrap = false, maxLines = 1).size.width
        }?.toDp() ?: 0.dp
    }
}

@Composable
internal fun MetricGrid(values: List<Pair<Int, String>>, prominent: Boolean = false) {
    val valueStyle = if (prominent) MiuixTheme.textStyles.title3 else MiuixTheme.textStyles.body1
    val requiredWidth = metricValueWidth(values.map { it.second }, valueStyle)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if ((maxWidth - 12.dp) / 2 >= requiredWidth) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            values.chunked(columns).forEach { cells ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        cells.forEach { (label, _) ->
                            Text(stringResource(label), Modifier.weight(1f), style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        cells.forEach { (_, value) ->
                            Text(value, Modifier.weight(1f), style = valueStyle)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MetricTable(headers: List<Int>, rows: List<List<String>>) {
    val required = metricValueWidth(rows.flatten(), MiuixTheme.textStyles.body2)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if ((maxWidth - 16.dp) / 3.2f >= required) {
                MetricTableRow(headers.map { stringResource(it) }, header = true)
                rows.forEach { MetricTableRow(it, header = false) }
            } else {
                rows.forEach { values ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        MetricCaption(values.first())
                        MetricPairs(headers.drop(1).zip(values.drop(1)))
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTableRow(values: List<String>, header: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        values.forEachIndexed { index, value ->
            Text(value, Modifier.weight(if (index == 0) 1.2f else 1f).alignByBaseline(),
                style = if (header) MiuixTheme.textStyles.footnote1 else MiuixTheme.textStyles.body2,
                color = if (header || index == 0) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onBackground,
                textAlign = if (index == 0) TextAlign.Start else TextAlign.End)
        }
    }
}

@Composable
internal fun MetricNote(@StringRes textRes: Int) = MetricCaption(stringResource(textRes))

@Composable
internal fun MetricCaption(text: String) {
    Text(text, style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
}

@Composable
internal fun timingMilliseconds(ns: Double): String =
    stringResource(R.string.performance_metric_ms, ns / 1_000_000.0)

/** Zero completed samples are not a measured zero-duration operation. */
internal fun measuredTimingTotal(timing: ActivityPathTiming): Double? =
    timing.takeIf { it.valid() && it.samples > 0L }?.totalNs?.toDouble()

@Composable
internal fun TimingDistribution(timing: ActivityPathTiming) {
    val bands = timing.verifiedBands()
    if (bands == null) {
        MetricNote(R.string.performance_timing_bands_unavailable)
        return
    }
    val labels = listOf(R.string.performance_band_under_one, R.string.performance_band_one_four,
        R.string.performance_band_four_eight, R.string.performance_band_eight_plus)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricNote(R.string.performance_timing_distribution)
        bands.forEachIndexed { index, count ->
            DistributionRow(labels[index], count, timing.samples)
        }
    }
}

@Composable
private fun DistributionRow(@StringRes label: Int, count: Long, samples: Long) {
    val scheme = MiuixTheme.colorScheme
    val fraction = if (samples > 0L) (count.toDouble() / samples).toFloat() else 0f
    // Upstream reserves a minimum capsule width, including at zero; mask the zero fill.
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1.5f), style = MiuixTheme.textStyles.footnote1,
            color = scheme.onSurfaceVariantSummary)
        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.weight(1f),
            colors = ProgressIndicatorDefaults.progressIndicatorColors(
                foregroundColor = if (count == 0L) scheme.secondaryContainer else scheme.primary,
            ))
        Text(count.toString(), Modifier.weight(0.5f), style = MiuixTheme.textStyles.body2, textAlign = TextAlign.End)
    }
}
