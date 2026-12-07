package com.chaners.guiyuan.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.performance.ActivityPathTiming
import top.yukonga.miuix.kmp.basic.BasicComponent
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
    val labels = values.map { stringResource(it.first) }
    val labelWidth = metricValueWidth(labels, MiuixTheme.textStyles.body2)
    val valueWidth = metricValueWidth(values.map { it.second }, MiuixTheme.textStyles.body1)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val inline = (maxWidth - 12.dp) / 2 >= maxOf(labelWidth, valueWidth)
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
internal fun metricValueWidth(values: List<String>, style: androidx.compose.ui.text.TextStyle): androidx.compose.ui.unit.Dp {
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
    val labels = values.map { stringResource(it.first) }
    val requiredWidth = maxOf(
        metricValueWidth(values.map { it.second }, valueStyle),
        metricValueWidth(labels, MiuixTheme.textStyles.body2),
    )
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
                        if (columns == 2 && cells.size == 1) Spacer(Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        cells.forEach { (_, value) ->
                            Text(value, Modifier.weight(1f), style = valueStyle)
                        }
                        if (columns == 2 && cells.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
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
