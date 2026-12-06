package com.chaners.guiyuan.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.performance.ActivityPathTiming
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The upstream bottom slot gives statistics full width while the icon stays beside its title. */
@Composable
internal fun MetricBlock(@StringRes titleRes: Int, content: @Composable () -> Unit) {
    BasicComponent(
        title = stringResource(titleRes),
        startAction = { SemanticLeadingIcon(performanceDetailIcon(titleRes)) },
        bottomAction = content,
    )
}

@Composable
internal fun MetricPairs(values: List<Pair<Int, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { (label, value) ->
            Row(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(label), Modifier.weight(1f), style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                Text(value, Modifier.weight(1f), style = MiuixTheme.textStyles.body1,
                    textAlign = TextAlign.End, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
internal fun MetricGrid(values: List<Pair<Int, String>>, prominent: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        values.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (label, value) ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(label), style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        Text(value, style = if (prominent) MiuixTheme.textStyles.title3 else MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MetricTable(headers: List<Int>, rows: List<List<String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MetricTableRow(headers.map { stringResource(it) }, header = true)
        rows.forEach { MetricTableRow(it, header = false) }
    }
}

@Composable
private fun MetricTableRow(values: List<String>, header: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        values.forEachIndexed { index, value ->
            Text(value, Modifier.weight(if (index == 0) 1.2f else 1f),
                style = if (header) MiuixTheme.textStyles.footnote1 else MiuixTheme.textStyles.body2,
                color = if (header || index == 0) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onBackground,
                textAlign = if (index == 0) TextAlign.Start else TextAlign.End)
        }
    }
}

@Composable
internal fun MetricNote(@StringRes textRes: Int) {
    Text(stringResource(textRes), style = MiuixTheme.textStyles.footnote1,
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
