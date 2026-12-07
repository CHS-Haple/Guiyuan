package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MetricTable(headers: List<Int>, rows: List<List<String>>) {
    val required = maxOf(
        metricValueWidth(rows.flatten(), MiuixTheme.textStyles.body2),
        metricValueWidth(headers.map { stringResource(it) }, MiuixTheme.textStyles.footnote1),
    )
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val useTable = (maxWidth - (8.dp * (headers.size - 1))) / (headers.size + 0.2f) >= required
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (useTable) {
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
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEachIndexed { index, value ->
            Text(value, Modifier.weight(if (index == 0) 1.2f else 1f).alignByBaseline(),
                style = if (header) MiuixTheme.textStyles.footnote1 else MiuixTheme.textStyles.body2,
                color = if (header || index == 0) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onBackground,
                textAlign = if (index == 0) TextAlign.Start else TextAlign.End)
        }
    }
}
