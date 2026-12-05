package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import top.yukonga.miuix.kmp.basic.DropdownDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbar
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.SelectAll
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.popup.OverlayDropdownPopup
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun HistoryFilterAction(
    filter: HistoryFilter,
    scenarios: List<PerformanceScenario>,
    onChange: (HistoryFilter) -> Unit,
) {
    val active = filter.scenario != null || filter.status != HistoryStatus.ALL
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
                DropdownItem(text = stringResource(R.string.performance_history_project), children = projects),
                DropdownItem(text = stringResource(R.string.performance_history_status_filter), children = statuses),
            )),
            DropdownEntry(items = listOf(DropdownItem(
                text = stringResource(R.string.diagnostics_filter_reset),
                enabled = active,
                onClick = { onChange(filter.copy(scenario = null, status = HistoryStatus.ALL)) },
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

internal enum class HistoryManagementCommand { TOGGLE_SORT, SELECT, CLEAR }

@Composable
internal fun HistoryManageAction(
    filter: HistoryFilter,
    canClear: Boolean,
    canSelect: Boolean,
    onCommand: (HistoryManagementCommand) -> Unit,
) {
    val label = stringResource(R.string.performance_history_manage)
    SettingsToolbarMenu(
        title = label,
        entries = listOf(
            DropdownEntry(items = listOf(
                DropdownItem(
                    text = stringResource(if (filter.newestFirst) R.string.performance_history_oldest else R.string.performance_history_newest),
                    onClick = { onCommand(HistoryManagementCommand.TOGGLE_SORT) },
                ),
                DropdownItem(text = stringResource(R.string.performance_history_select), enabled = canSelect && canClear, onClick = { onCommand(HistoryManagementCommand.SELECT) }),
            )),
            DropdownEntry(items = listOf(DropdownItem(
                text = stringResource(R.string.performance_history_clear),
                enabled = canClear,
                onClick = { onCommand(HistoryManagementCommand.CLEAR) },
            ))),
        ),
    ) {
        Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.More), contentDescription = label, modifier = Modifier.size(28.dp))
    }
}

@Composable
internal fun HistoryRecordMenu(
    report: PerformanceReportActions,
    canDelete: Boolean,
    toolbar: Boolean = false,
    onDelete: () -> Unit,
) {
    val label = stringResource(R.string.performance_history_manage)
    var expanded by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    Box {
        TooltipBox(text = label) {
            val open = { if (!expanded && pending == null) expanded = true }
            val icon: @Composable () -> Unit = {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                    contentDescription = label,
                    modifier = if (toolbar) Modifier.size(28.dp) else Modifier,
                )
            }
            if (toolbar && isRuntimeShaderSupported()) GlassIconButton(onClick = open, content = icon)
            else IconButton(onClick = open, content = icon)
        }
        OverlayDropdownPopup(
            entries = listOf(
                DropdownEntry(items = listOf(
                    DropdownItem(text = stringResource(R.string.performance_export), enabled = report.enabled,
                        icon = { modifier -> Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Download), contentDescription = null, modifier = modifier) },
                        onClick = { pending = report.onExport }),
                    DropdownItem(text = stringResource(R.string.performance_share), enabled = report.enabled,
                        icon = { modifier -> Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Share), contentDescription = null, modifier = modifier) },
                        onClick = { pending = report.onShare }),
                )),
                DropdownEntry(items = listOf(DropdownItem(
                    text = stringResource(R.string.performance_history_delete),
                    enabled = canDelete,
                    icon = { modifier -> Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete), contentDescription = null, modifier = modifier) },
                    onClick = { pending = onDelete },
                ))),
            ),
            show = expanded,
            onDismiss = { expanded = false },
            onDismissFinished = { val action = pending; pending = null; action?.invoke() },
            maxHeight = null,
            dropdownColors = DropdownDefaults.dropdownColors(),
            renderInRootScaffold = true,
            collapseOnSelection = true,
        )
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
        GlassFloatingToolbar(backdrop = LocalGlassBackdrop.current) {
            TooltipBox(text = compareLabel) {
                IconButton(onClick = onCompare, enabled = canCompare) {
                    Icon(painter = painterResource(R.drawable.ic_material_symbol_swap_horiz), contentDescription = compareLabel)
                }
            }
            TooltipBox(text = label) {
                IconButton(onClick = onDelete, enabled = enabled) {
                    Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete), contentDescription = label)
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
        summary = if (request?.all == true) stringResource(R.string.performance_history_clear_confirm)
            else stringResource(R.string.performance_history_delete_confirm, request?.ids?.size ?: 0),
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
