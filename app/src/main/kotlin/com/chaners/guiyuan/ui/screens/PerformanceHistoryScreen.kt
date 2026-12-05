package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceHistoryState
import com.chaners.guiyuan.system.PerformanceResultSnapshot
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.system.PerformanceState
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class HistoryStatus { ALL, FINISHED, INTERRUPTED, CANCELLED }

internal data class HistoryFilter(
    val scenario: PerformanceScenario? = null,
    val status: HistoryStatus = HistoryStatus.ALL,
    val newestFirst: Boolean = true,
) {
    fun visible(records: List<PerformanceResultSnapshot>): List<PerformanceResultSnapshot> {
        val filtered = records.filter {
            (scenario == null || it.state.scenario == scenario) && when (status) {
                HistoryStatus.ALL -> true
                HistoryStatus.FINISHED -> it.state is PerformanceState.Finished
                HistoryStatus.INTERRUPTED -> it.state is PerformanceState.Interrupted
                HistoryStatus.CANCELLED -> it.state is PerformanceState.Cancelled
            }
        }
        return if (newestFirst) filtered else filtered.asReversed()
    }
}

internal data class HistoryDeletion(val ids: Set<String>, val all: Boolean = false)

/** Reads the terminal publisher, never starts or repeats a measurement. */
@Composable
internal fun PerformanceHistoryScreen(onBack: () -> Unit, selecting: Boolean, onSelectingChange: (Boolean) -> Unit) {
    val session = (LocalContext.current.applicationContext as GyApplication).performanceSession
    val history by session.history.collectAsState()
    val busy by session.busy.collectAsState()
    val historyBusy by session.historyBusy.collectAsState()
    val records = history.records
    LaunchedEffect(busy) { if (!busy) session.loadHistory() }
    var selected by remember { mutableStateOf<PerformanceResultSnapshot?>(null) }
    var detailsVisible by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(HistoryFilter()) }
    var checked by remember { mutableStateOf(emptySet<String>()) }
    var deletion by remember { mutableStateOf<HistoryDeletion?>(null) }
    var deleteVisible by remember { mutableStateOf(false) }
    val visible = filter.visible(records)
    val visibleIds = visible.mapTo(mutableSetOf()) { it.id }
    val chosen = checked.intersect(visibleIds)
    val manageable = history.loaded && !busy && !historyBusy
    val snackbar = remember { SnackbarHostState() }
    val dispatcher = rememberPerformanceReportDispatcher(snackbar)
    val report = dispatcher.actions(selected?.state, selected?.reportContext).let { it.copy(enabled = it.enabled && manageable) }
    val scope = rememberCoroutineScope()
    val deleted = stringResource(R.string.performance_history_deleted)
    val failed = stringResource(R.string.performance_history_delete_failed)

    fun exitSelection() {
        onSelectingChange(false)
        checked = emptySet()
    }

    fun toggleRecord(id: String) {
        if (!manageable || id !in visibleIds) return
        checked = if (id in chosen) chosen - id else chosen + id
    }

    fun requestDelete(request: HistoryDeletion) {
        if (!manageable || deleteVisible) return
        deletion = request
        deleteVisible = true
    }

    fun confirmDelete() {
        val request = deletion ?: return
        if (!manageable) return
        scope.launch {
            val success = if (request.all) session.clearHistory() else session.deleteHistory(request.ids)
            deleteVisible = false
            if (success) exitSelection()
            snackbar.showSnackbar(if (success) deleted else failed)
        }
    }

    SettingsPage(
        title = if (selecting) stringResource(R.string.performance_history_selected, chosen.size)
            else stringResource(R.string.performance_history_title),
        keepCompactTitle = selecting,
        onBack = { if (selecting) exitSelection() else onBack() },
        snackbarHost = { SnackbarHost(state = snackbar) },
        actions = {
            if (selecting) {
                HistorySelectAllAction(
                    enabled = manageable && visibleIds.isNotEmpty(),
                    onClick = { checked = if (chosen == visibleIds) emptySet() else visibleIds },
                )
            } else {
                HistoryFilterAction(filter, records.map { it.state.scenario }.distinct()) { filter = it }
                HistoryManageAction(filter, manageable && records.isNotEmpty(), visible.isNotEmpty()) { command ->
                    when (command) {
                        HistoryManagementCommand.TOGGLE_SORT -> filter = filter.copy(newestFirst = !filter.newestFirst)
                        HistoryManagementCommand.SELECT -> { checked = emptySet(); onSelectingChange(true) }
                        HistoryManagementCommand.CLEAR -> requestDelete(HistoryDeletion(emptySet(), all = true))
                    }
                }
            }
        },
        bottomBar = {
            if (selecting) HistorySelectionToolbar(
                enabled = manageable && chosen.isNotEmpty(),
                onDelete = { requestDelete(HistoryDeletion(chosen)) },
            )
        },
        background = { padding ->
            if (visible.isEmpty()) {
                HistoryEmptyState(
                    modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 28.dp),
                    history = history,
                )
            }
        },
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
            HistoryDeleteDialog(
                show = deleteVisible, request = deletion, busy = historyBusy,
                onDismiss = { deleteVisible = false },
                onDismissFinished = { if (!deleteVisible) deletion = null },
                onConfirm = ::confirmDelete,
            )
        },
    ) {
        items(visible, key = { it.id }) { record ->
            HistoryRecordCard(
                record = record,
                checked = if (selecting) record.id in chosen else null,
                manageable = manageable,
                onClick = {
                    if (selecting) toggleRecord(record.id)
                    else { selected = record; detailsVisible = true }
                },
            ) {
                if (!selecting) HistoryRecordMenu(
                    dispatcher.actions(record.state, record.reportContext).let { it.copy(enabled = it.enabled && manageable) },
                    manageable,
                    onDelete = { requestDelete(HistoryDeletion(setOf(record.id))) },
                )
            }
        }
        if (history.failed && visible.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.performance_history_failed),
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun HistoryRecordCard(
    record: PerformanceResultSnapshot,
    checked: Boolean?,
    manageable: Boolean,
    onClick: () -> Unit,
    menu: @Composable () -> Unit,
) {
    Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
        BasicComponent(
            title = record.state.plan.taskSummary(),
            summary = historySummary(record),
            startAction = if (checked != null) {
                {
                    Checkbox(
                        state = if (checked) ToggleableState.On else ToggleableState.Off,
                        onClick = null,
                        enabled = manageable,
                    )
                }
            } else null,
            endActions = { menu() },
            onClick = onClick,
        )
    }
}

@Composable
private fun HistoryEmptyState(modifier: Modifier, history: PerformanceHistoryState) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(
            stringResource(when {
                history.failed -> R.string.performance_history_failed
                !history.loaded -> R.string.performance_history_loading
                history.records.isEmpty() -> R.string.performance_history_empty
                else -> R.string.performance_history_no_matches
            }),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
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
