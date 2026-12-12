package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import com.chaners.guiyuan.ui.components.UiDialogButton
import com.chaners.guiyuan.ui.components.UiOverlayDialog
import com.chaners.guiyuan.ui.components.dialogActionGap
import com.chaners.guiyuan.ui.glass.GlassIconButton
import top.yukonga.miuix.kmp.basic.Badge
import top.yukonga.miuix.kmp.basic.BadgedBox
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.MoreCircle
import top.yukonga.miuix.kmp.icon.symbol.SelectAll
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun HistoryFilterAction(
    filter: HistoryFilter,
    scenarios: List<PerformanceScenario>,
    onChange: (HistoryFilter) -> Unit,
) {
    val active = filter.hasFilters
    val label = stringResource(R.string.performance_history_filter)
    val projects = (listOf<PerformanceScenario?>(null) + scenarios).map { scenario ->
        DropdownItem(
            text = stringResource(scenario?.titleRes() ?: R.string.performance_history_all),
            selected = scenario == filter.scenario,
            onClick = { onChange(filter.copy(scenario = scenario)) },
        )
    }
    val statuses = HistoryStatus.entries.map { status ->
        DropdownItem(
            text = stringResource(when (status) {
                HistoryStatus.ALL -> R.string.performance_history_all
                HistoryStatus.FINISHED -> R.string.performance_history_finished
                HistoryStatus.INTERRUPTED -> R.string.performance_interrupted
                HistoryStatus.CANCELLED -> R.string.performance_cancelled
            }),
            selected = filter.status == status,
            onClick = { onChange(filter.copy(status = status)) },
        )
    }
    SettingsToolbarMenu(
        title = label,
        entries = listOf(
            DropdownEntry(items = listOf(
                DropdownItem(
                    text = stringResource(R.string.performance_history_project),
                    summary = stringResource(filter.scenario?.titleRes() ?: R.string.performance_history_all),
                    children = projects,
                ),
                DropdownItem(
                    text = stringResource(R.string.performance_history_status_filter),
                    summary = statuses[filter.status.ordinal].text,
                    children = statuses,
                ),
            )),
            DropdownEntry(items = listOf(DropdownItem(
                text = stringResource(R.string.diagnostics_filter_reset),
                enabled = active,
                onClick = { onChange(filter.resetFilters()) },
            ))),
        ),
        collapseOnSelection = false,
        horizontalAlignment = Alignment.Start,
    ) {
        BadgedBox(badge = { if (active) Badge(containerColor = MiuixTheme.colorScheme.primary) }) {
            Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Filter), contentDescription = label, modifier = Modifier.size(28.dp))
        }
    }
}

internal enum class HistoryManagementCommand { SELECT, CLEAR }

@Composable
internal fun HistoryManageAction(
    filter: HistoryFilter,
    canClear: Boolean,
    canSelect: Boolean,
    onSort: (Boolean) -> Unit,
    onCommand: (HistoryManagementCommand) -> Unit,
) {
    val label = stringResource(R.string.performance_history_manage)
    val orders = listOf(true, false).map { newest ->
        DropdownItem(
            text = stringResource(if (newest) R.string.performance_history_newest else R.string.performance_history_oldest),
            selected = filter.newestFirst == newest,
            onClick = { onSort(newest) },
        )
    }
    SettingsToolbarMenu(
        title = label,
        entries = listOf(
            DropdownEntry(items = listOf(DropdownItem(
                text = stringResource(R.string.performance_history_sort),
                summary = stringResource(if (filter.newestFirst) R.string.performance_history_newest else R.string.performance_history_oldest),
                children = orders,
            ))),
            DropdownEntry(items = listOf(
                DropdownItem(text = stringResource(R.string.performance_history_select), enabled = canSelect && canClear, onClick = { onCommand(HistoryManagementCommand.SELECT) }),
                DropdownItem(
                    text = stringResource(R.string.performance_history_clear),
                    enabled = canClear,
                    onClick = { onCommand(HistoryManagementCommand.CLEAR) },
                ),
            )),
        ),
    ) {
        Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.MoreCircle), contentDescription = label, modifier = Modifier.size(28.dp))
    }
}

@Composable
internal fun HistorySelectAllAction(enabled: Boolean, onClick: () -> Unit) {
    val label = stringResource(R.string.performance_history_select_all)
    TooltipBox(text = label) {
        GlassIconButton(onClick = onClick, enabled = enabled) {
            Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.SelectAll), contentDescription = label, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
internal fun HistorySelectionToolbar(enabled: Boolean, canCompare: Boolean, onDelete: () -> Unit, onCompare: () -> Unit) {
    val label = stringResource(R.string.performance_history_delete)
    val compareLabel = stringResource(R.string.performance_compare)
    Box(
        modifier = Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
        contentAlignment = Alignment.Center,
    ) {
        GlassFloatingToolbar(backdrop = LocalGlassBackdrop.current, cornerRadius = 20.dp) {
            Row(
                modifier = Modifier.padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TooltipBox(text = compareLabel) {
                    IconButton(onClick = onCompare, enabled = canCompare) {
                        Icon(
                            painter = painterResource(R.drawable.ic_material_symbol_swap_horiz),
                            contentDescription = compareLabel,
                            modifier = Modifier.alpha(if (canCompare) 1f else 0.38f),
                        )
                    }
                }
                TooltipBox(text = label) {
                    IconButton(onClick = onDelete, enabled = enabled) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                            contentDescription = label,
                            modifier = Modifier.alpha(if (enabled) 1f else 0.38f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun HistoryDeleteDialog(
    overlay: HistoryOverlay<HistoryDeletion>,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismissFinished: () -> Unit = {},
) {
    val request = overlay.value
    UiOverlayDialog(
        show = overlay.visible,
        title = stringResource(if (request?.all == true) R.string.performance_history_clear else R.string.performance_history_delete),
        summary = when {
            request?.all == true -> stringResource(R.string.performance_history_clear_confirm)
            request?.ids?.size == 1 -> stringResource(R.string.performance_history_delete_single_confirm)
            else -> stringResource(R.string.performance_history_delete_confirm, request?.ids?.size ?: 0)
        },
        onDismissRequest = { if (!busy) overlay.dismiss() },
        onDismissFinished = {
            overlay.finishDismiss()
            onDismissFinished()
        },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(dialogActionGap())) {
            UiDialogButton(text = stringResource(R.string.cancel), modifier = Modifier.weight(1f), enabled = !busy, onClick = overlay::dismiss)
            UiDialogButton(
                text = stringResource(R.string.performance_history_delete_action),
                modifier = Modifier.weight(1f),
                enabled = !busy,
                role = GlassDialogButtonRole.Destructive,
                onClick = onConfirm,
            )
        }
    }
}
