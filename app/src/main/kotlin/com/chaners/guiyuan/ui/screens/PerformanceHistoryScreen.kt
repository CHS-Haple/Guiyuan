package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceResultSnapshot
import com.chaners.guiyuan.system.PerformanceState
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Reads the terminal publisher, never starts or repeats a measurement. */
@Composable
internal fun PerformanceHistoryScreen(onBack: () -> Unit) {
    val session = (LocalContext.current.applicationContext as GyApplication).performanceSession
    val history by session.history.collectAsState()
    val busy by session.busy.collectAsState()
    val records = history.records
    LaunchedEffect(busy) { if (!busy) session.loadHistory() }
    var selected by remember { mutableStateOf<PerformanceResultSnapshot?>(null) }
    var detailsVisible by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val report = rememberPerformanceReportActions(selected?.state, selected?.reportContext, snackbar)
    SettingsPage(
        title = stringResource(R.string.performance_history_title),
        onBack = onBack,
        snackbarHost = { SnackbarHost(state = snackbar) },
        overlay = {
            selected?.let { record ->
                PerformanceDetailsSheet(
                    show = detailsVisible,
                    state = record.state,
                    reportContext = record.reportContext,
                    onDismiss = { detailsVisible = false },
                    onDismissFinished = { if (!detailsVisible) selected = null },
                    report = report,
                )
            }
        },
    ) {
        if (records.isEmpty()) {
            item {
                Text(
                    text = stringResource(when {
                        history.failed -> R.string.performance_history_failed
                        !history.loaded -> R.string.performance_history_loading
                        else -> R.string.performance_history_empty
                    }),
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 16.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        } else {
            items(records, key = { it.id }) { record ->
                Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
                    BasicComponent(
                        title = record.state.plan.taskSummary(),
                        summary = historySummary(record),
                        onClick = {
                            selected = record
                            detailsVisible = true
                        },
                    )
                }
            }
        }
        if (history.loaded && records.isNotEmpty()) {
            item {
                Text(
                    text = if (history.failed) stringResource(R.string.performance_history_failed)
                    else stringResource(R.string.performance_history_retention, com.chaners.guiyuan.system.PerformanceHistoryStore.MAX_RECORDS),
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun historySummary(record: PerformanceResultSnapshot): String {
    val time = performanceTimestamp(record.reportContext?.startedAt)
    val status = when (record.state) {
        is PerformanceState.Interrupted -> R.string.performance_interrupted
        is PerformanceState.Cancelled -> R.string.performance_cancelled
        else -> null
    }
    return if (status == null) time
    else stringResource(R.string.performance_history_status, time, stringResource(status))
}
