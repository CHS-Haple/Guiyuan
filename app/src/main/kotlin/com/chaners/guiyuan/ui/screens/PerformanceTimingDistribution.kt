package com.chaners.guiyuan.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.performance.ActivityPathTiming
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun TimingDistribution(timing: ActivityPathTiming) {
    val bands = timing.verifiedBands()
    if (bands == null) {
        MetricNote(R.string.performance_timing_bands_unavailable)
        return
    }
    val labels = listOf(R.string.performance_band_under_one, R.string.performance_band_one_four,
        R.string.performance_band_four_eight, R.string.performance_band_eight_plus)
    val labelWidth = metricValueWidth(labels.map { stringResource(it) }, MiuixTheme.textStyles.footnote1)
    val countWidth = metricValueWidth(bands.map { it.toString() }, MiuixTheme.textStyles.body2)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val unitWidth = (maxWidth - 16.dp) / 3
        val inline = labelWidth <= unitWidth * 1.5f && countWidth <= unitWidth * 0.5f
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricNote(R.string.performance_timing_distribution)
            bands.forEachIndexed { index, count ->
                DistributionRow(labels[index], count, timing.samples, inline)
            }
        }
    }
}

@Composable
private fun DistributionRow(@StringRes label: Int, count: Long, samples: Long, inline: Boolean) {
    val scheme = MiuixTheme.colorScheme
    val fraction = if (samples > 0L) (count.toDouble() / samples).toFloat() else 0f
    if (inline) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(label), Modifier.weight(1.5f), style = MiuixTheme.textStyles.footnote1,
                color = scheme.onSurfaceVariantSummary)
            DistributionBar(fraction, count, Modifier.weight(1f))
            Text(count.toString(), Modifier.weight(0.5f), style = MiuixTheme.textStyles.body2, textAlign = TextAlign.End)
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(label), Modifier.weight(1f), style = MiuixTheme.textStyles.footnote1,
                    color = scheme.onSurfaceVariantSummary)
                Text(count.toString(), style = MiuixTheme.textStyles.body2, textAlign = TextAlign.End)
            }
            DistributionBar(fraction, count, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun DistributionBar(fraction: Float, count: Long, modifier: Modifier) {
    val scheme = MiuixTheme.colorScheme
    // Upstream reserves a minimum capsule width, including at zero; mask the zero fill.
    LinearProgressIndicator(progress = { fraction }, modifier = modifier,
        colors = ProgressIndicatorDefaults.progressIndicatorColors(
            foregroundColor = if (count == 0L) scheme.secondaryContainer else scheme.primary,
        ))
}
