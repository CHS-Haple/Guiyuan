package com.chaners.guiyuan.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.chaners.guiyuan.GyApplication
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceHistoryState
import com.chaners.guiyuan.system.PerformanceResultSnapshot
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.system.PerformanceHistoryAccess
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.system.comparePerformanceHistory
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.IconButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbarDefaults
import top.yukonga.miuix.kmp.glass.GlassMotion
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
    val hasFilters: Boolean get() = scenario != null || status != HistoryStatus.ALL

    fun resetFilters(): HistoryFilter = copy(scenario = null, status = HistoryStatus.ALL)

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
    val historyAccess = session.historyAccess
    val history by historyAccess.history.collectAsState()
    val busy by session.busy.collectAsState()
    val historyBusy by historyAccess.historyBusy.collectAsState()
    LaunchedEffect(busy) { if (!busy) historyAccess.loadHistory() }
    val interaction = remember { HistoryPageInteraction() }
    val listState = rememberLazyListState()
    val view = HistoryPageView(history, selecting, historyBusy, busy, interaction)
    val snackbar = remember { SnackbarHostState() }
    val dispatcher = rememberPerformanceReportDispatcher(snackbar)
    val confirmDelete = rememberHistoryDeleteAction(historyAccess, view, interaction, snackbar, onSelectingChange)

    // Consume selection-mode Back before NavDisplay starts a page-pop animation.
    // The entry-scoped dispatcher is disabled when this page is covered.
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = selecting,
        onBackCompleted = { interaction.exitSelection(onSelectingChange) },
    )
    SettingsPage(
        title = if (selecting) stringResource(R.string.performance_history_selected, view.chosen.size)
            else stringResource(R.string.performance_history_title),
        listState = listState,
        onBack = { if (selecting) interaction.exitSelection(onSelectingChange) else onBack() },
        snackbarHost = { SnackbarHost(state = snackbar) },
        navigationActions = {
            if (!selecting) HistoryFilterAction(interaction.filter, PerformanceScenario.selectable) { interaction.filter = it }
        },
        actions = { HistoryToolbar(view, interaction, onSelectingChange) },
        background = { padding ->
            if (view.visible.isEmpty()) HistoryEmptyState(
                modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 28.dp),
                history = history,
            )
        },
        overlay = {
            HistorySelectionOverlay(view, interaction)
            HistoryOverlays(view, interaction, dispatcher, confirmDelete)
        },
    ) {
        historyRows(view, interaction, dispatcher, onSelectingChange)
    }
}

/** Overlay outside the recorded content backdrop, so glass never samples itself. */
@Composable
private fun HistorySelectionOverlay(view: HistoryPageView, interaction: HistoryPageInteraction) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = view.selecting,
            enter = fadeIn(GlassMotion.fadeIn()) + slideInVertically(GlassMotion.navShowHide()) { it },
            exit = fadeOut(GlassMotion.fadeOut()) + slideOutVertically(GlassMotion.navShowHide()) { it },
        ) {
            HistorySelectionToolbar(
                enabled = view.selecting && view.manageable && view.chosen.isNotEmpty(),
                canCompare = view.selecting && view.manageable && view.chosen.size == 2,
                onDelete = { interaction.requestDelete(HistoryDeletion(view.chosen), view.selecting && view.manageable) },
                onCompare = {
                    val pair = view.records.filter { it.id in view.chosen }
                    if (view.selecting && pair.size == 2 && view.manageable) {
                        interaction.comparison.open(comparePerformanceHistory(pair[1], pair[0]))
                    }
                },
            )
        }
    }
}

@Composable
private fun rememberHistoryDeleteAction(
    historyAccess: PerformanceHistoryAccess,
    view: HistoryPageView,
    interaction: HistoryPageInteraction,
    snackbar: SnackbarHostState,
    onSelectingChange: (Boolean) -> Unit,
): () -> Unit {
    val scope = rememberCoroutineScope()
    val deleted = stringResource(R.string.performance_history_deleted)
    val failed = stringResource(R.string.performance_history_delete_failed)
    return {
        val request = interaction.deletion.value
        if (request != null && interaction.deletion.visible && view.manageable && !historyAccess.historyBusy.value) {
            scope.launch {
                val success = if (request.all) historyAccess.clearHistory() else historyAccess.deleteHistory(request.ids)
                interaction.deletion.dismiss()
                if (success) interaction.exitSelection(onSelectingChange)
                snackbar.showSnackbar(if (success) deleted else failed)
            }
        }
    }
}

@Composable
private fun HistoryToolbar(view: HistoryPageView, interaction: HistoryPageInteraction, onSelectingChange: (Boolean) -> Unit) {
    if (view.selecting) {
        HistorySelectAllAction(
            enabled = view.manageable && view.visibleIds.isNotEmpty(),
            onClick = { interaction.checked = if (view.chosen == view.visibleIds) emptySet() else view.visibleIds },
        )
    } else {
        HistoryManageAction(
            filter = interaction.filter,
            canClear = view.manageable && view.records.isNotEmpty(),
            canSelect = view.visible.isNotEmpty(),
            onSort = { interaction.filter = interaction.filter.copy(newestFirst = it) },
        ) { command ->
            interaction.manage(command, view, onSelectingChange)
        }
    }
}

@Composable
private fun HistoryOverlays(
    view: HistoryPageView,
    interaction: HistoryPageInteraction,
    dispatcher: PerformanceReportDispatcher,
    confirmDelete: () -> Unit,
) {
    val details = interaction.details
    details.value?.let { record ->
        val report = dispatcher.actions(record.state, record.reportContext).let { it.copy(enabled = it.enabled && view.manageable) }
        PerformanceDetailsSheet(
            show = details.visible,
            data = PerformanceDetailsData(
                record.state, record.reportContext, report,
                ReportMenuDeletion(view.manageable) { interaction.deleteFromDetails(record.id, view) },
            ),
            onDismiss = details::dismiss,
            onDismissFinished = {
                details.finishDismiss()
                interaction.deliverDetailDeletion(view.manageable)
            },
        )
    }
    interaction.comparison.value?.let { comparison ->
        PerformanceComparisonSheet(interaction.comparison, comparison)
    }
    HistoryDeleteDialog(interaction.deletion, view.historyBusy, confirmDelete)
}

private fun LazyListScope.historyRows(
    view: HistoryPageView,
    interaction: HistoryPageInteraction,
    dispatcher: PerformanceReportDispatcher,
    onSelectingChange: (Boolean) -> Unit,
) {
    if (view.visible.isNotEmpty()) {
        item(key = "history-leading-space") { Spacer(Modifier.height(12.dp)) }
    }
    items(view.visible, key = { it.id }) { record ->
        HistoryRecordCard(
            record = record,
            view = view,
            interaction = interaction,
            onSelectingChange = onSelectingChange,
        ) {
            if (!view.selecting) PerformanceReportMenu(
                report = dispatcher.actions(record.state, record.reportContext).let { it.copy(enabled = it.enabled && view.manageable) },
                placement = ReportMenuPlacement.RECORD,
                deletion = ReportMenuDeletion(view.manageable) {
                    interaction.requestDelete(HistoryDeletion(setOf(record.id)), view.manageable)
                },
            )
        }
    }
    item(key = "selection-toolbar-space") {
        AnimatedVisibility(
            visible = view.selecting,
            enter = expandVertically(animationSpec = GlassMotion.navShowHide()),
            exit = shrinkVertically(animationSpec = GlassMotion.navShowHide()),
        ) {
            val padding = GlassFloatingToolbarDefaults.OutSidePadding
            val height = IconButtonDefaults.MinHeight + 16.dp + padding.calculateTopPadding() + padding.calculateBottomPadding()
            Spacer(Modifier.height(height))
        }
    }
    if (view.history.failed && view.visible.isNotEmpty()) {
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

@Composable
private fun HistoryRecordCard(
    record: PerformanceResultSnapshot,
    view: HistoryPageView,
    interaction: HistoryPageInteraction,
    onSelectingChange: (Boolean) -> Unit,
    menu: @Composable () -> Unit,
) {
    val checked = if (view.selecting) record.id in view.chosen else null
    val manageable = view.manageable
    Card(modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 12.dp)) {
        val longClickLabel = stringResource(R.string.performance_history_select)
        BasicComponent(
            modifier = Modifier.combinedClickable(
                enabled = checked == null || manageable,
                onClick = {
                    if (view.selecting) interaction.toggleRecord(record.id, view)
                    else interaction.details.open(record)
                },
                onLongClick = if (manageable && checked == null) {
                    { interaction.selectRecord(record.id, view, onSelectingChange) }
                } else null,
                onLongClickLabel = longClickLabel,
            ).then(if (checked != null) Modifier.semantics { selected = checked } else Modifier),
            enabled = checked == null || manageable,
            title = record.state.plan.taskSummary(),
            summary = historySummary(record),
            endActions = {
                Box(
                    modifier = Modifier.size(IconButtonDefaults.MinWidth, IconButtonDefaults.MinHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    if (checked == null) menu()
                    else Checkbox(
                        state = if (checked) ToggleableState.On else ToggleableState.Off,
                        onClick = null,
                        enabled = manageable,
                    )
                }
            },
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
