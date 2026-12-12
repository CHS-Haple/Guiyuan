package com.chaners.guiyuan.ui.screens

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import com.chaners.guiyuan.ui.glass.GlassIconButton as ToolbarGlassIconButton
import com.chaners.guiyuan.ui.glass.GlassTransformPopup
import com.chaners.guiyuan.ui.glass.glassPopupAnchor
import com.chaners.guiyuan.ui.glass.glassPopupAnchorContent
import com.chaners.guiyuan.ui.glass.rememberGlassPopupAnchor
import kotlinx.coroutines.flow.first
import top.yukonga.miuix.kmp.basic.DropdownDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.IconButtonDefaults
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheetDefaults
import top.yukonga.miuix.kmp.glass.GlassIconButton as SheetGlassIconButton
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.MoreCircle
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.popup.OverlayDropdownPopup
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.DialogLayout
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.PopupLayout

internal enum class ReportMenuPlacement {
    PAGE, RECORD, SHEET_GLASS, SHEET_PLAIN;
    val isSheet: Boolean get() = this == SHEET_GLASS || this == SHEET_PLAIN
}

internal data class ReportMenuDeletion(val enabled: Boolean, val onDelete: () -> Unit)

private data class ReportMenuItem(
    val title: String,
    val icon: ImageVector,
    val enabled: Boolean,
    val action: () -> Unit,
)

@Composable
private fun reportMenuGroups(report: PerformanceReportActions, deletion: ReportMenuDeletion?): List<List<ReportMenuItem>> {
    val export = ReportMenuItem(
        stringResource(R.string.performance_export), remember { MiuixIcons.Symbol.Download.toImageVector() },
        report.enabled, report.onExport,
    )
    val share = ReportMenuItem(
        stringResource(R.string.performance_share), remember { MiuixIcons.Symbol.Share.toImageVector() },
        report.enabled, report.onShare,
    )
    return if (deletion == null) listOf(listOf(export, share)) else listOf(
        listOf(export, share),
        listOf(ReportMenuItem(
            stringResource(R.string.performance_history_delete), remember { MiuixIcons.Symbol.Delete.toImageVector() },
            deletion.enabled, deletion.onDelete,
        )),
    )
}

/** One report action model and transform lifecycle for page, history row and sheet. */
@Composable
internal fun PerformanceReportMenu(
    report: PerformanceReportActions,
    placement: ReportMenuPlacement,
    deletion: ReportMenuDeletion? = null,
    backdrop: Backdrop? = LocalGlassBackdrop.current,
    scrolled: Boolean = false,
) {
    val state = remember { ReportMenuInteraction() }
    DisposableEffect(state) { onDispose { state.retire() } }
    val groups = reportMenuGroups(report, deletion)
    if (isRuntimeShaderSupported() && backdrop != null) {
        GlassReportMenu(state, groups, placement, backdrop, scrolled)
    } else {
        NativeReportMenu(state, groups, placement)
    }
}

@Composable
private fun GlassReportMenu(
    state: ReportMenuInteraction,
    groups: List<List<ReportMenuItem>>,
    placement: ReportMenuPlacement,
    backdrop: Backdrop,
    scrolled: Boolean,
) {
    val anchor = rememberGlassPopupAnchor()
    val haptic = LocalHapticFeedback.current
    val radius = when (placement) {
        ReportMenuPlacement.PAGE -> GlassTopAppBarDefaults.ButtonSize / 2
        ReportMenuPlacement.SHEET_GLASS -> GlassBottomSheetDefaults.ButtonSize / 2
        else -> IconButtonDefaults.MinHeight / 2
    }
    val floating = placement == ReportMenuPlacement.PAGE || (placement == ReportMenuPlacement.SHEET_GLASS && scrolled)
    LaunchedEffect(state.mounted.value, state.expanded) {
        if (state.mounted.value && state.opened && !state.expanded) {
            snapshotFlow { anchor.contentHidden }.first { !it }
            state.finishDismiss()
        }
    }
    ReportMenuTrigger(
        placement, glass = true,
        modifier = Modifier.glassPopupAnchor(anchor, cornerRadius = radius, floating = floating),
        contentModifier = Modifier.glassPopupAnchorContent(anchor),
        onClick = { if (state.requestOpen()) haptic.performHapticFeedback(HapticFeedbackType.ContextClick) },
    )
    ReportMenuRoot(state, placement.isSheet) {
        GlassTransformPopup(
            show = state.expanded,
            onDismissRequest = state::dismiss,
            anchor = anchor,
            backdrop = backdrop,
            anchorContent = { ReportMoreIcon(placement, null) },
        ) {
            GlassReportItems(groups) { action ->
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                state.select(action)
            }
        }
    }
}

@Composable
private fun ReportMenuRoot(state: ReportMenuInteraction, sheet: Boolean, content: @Composable BoxScope.() -> Unit) {
    if (!state.mounted.value) return
    val root: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize()) {
            LaunchedEffect(Unit) { state.show() }
            content()
        }
    }
    if (sheet) {
        // Like the battery scheme editor, the popup must be above the sheet's dialog layer.
        DialogLayout(
            visible = state.mounted,
            enableWindowDim = false,
            enableAutoLargeScreen = false,
            enterTransition = EnterTransition.None,
            exitTransition = ExitTransition.None,
            renderInRootScaffold = true,
            content = root,
        )
    } else {
        PopupLayout(
            visible = state.mounted,
            enableWindowDim = false,
            enableBackHandler = false,
            enterTransition = EnterTransition.None,
            exitTransition = ExitTransition.None,
            renderInRootScaffold = true,
            content = root,
        )
    }
}

@Composable
private fun GlassReportItems(groups: List<List<ReportMenuItem>>, onSelect: (() -> Unit) -> Unit) {
    groups.forEachIndexed { index, group ->
        if (index > 0) HorizontalDivider(
            modifier = Modifier.padding(
                horizontal = GlassPopupDefaults.DividerPaddingHorizontal,
                vertical = GlassPopupDefaults.DividerPaddingVertical,
            ),
            thickness = GlassPopupDefaults.DividerThickness,
        )
        group.forEach { item ->
            GlassPopupItem(
                text = item.title,
                icon = item.icon,
                enabled = item.enabled,
                onClick = { onSelect(item.action) },
            )
        }
    }
}

@Composable
private fun ReportMenuTrigger(
    placement: ReportMenuPlacement,
    glass: Boolean,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val label = stringResource(if (placement.isSheet) R.string.performance_detail_more else R.string.performance_history_manage)
    TooltipBox(text = label) {
        val icon: @Composable () -> Unit = {
            ReportMoreIcon(placement, label, contentModifier)
        }
        when {
            glass && placement == ReportMenuPlacement.PAGE -> ToolbarGlassIconButton(onClick = onClick, modifier = modifier, content = icon)
            glass && placement == ReportMenuPlacement.SHEET_GLASS -> SheetGlassIconButton(onClick = onClick, modifier = modifier, content = icon)
            else -> IconButton(onClick = onClick, modifier = modifier, content = icon)
        }
    }
}

@Composable
private fun ReportMoreIcon(placement: ReportMenuPlacement, label: String?, modifier: Modifier = Modifier) {
    Icon(
        painter = rememberSymbolPainter(
            if (placement == ReportMenuPlacement.RECORD) MiuixIcons.Symbol.More else MiuixIcons.Symbol.MoreCircle,
        ),
        contentDescription = label,
        modifier = modifier.then(if (placement == ReportMenuPlacement.PAGE) Modifier.size(28.dp) else Modifier),
    )
}

@Composable
private fun NativeReportMenu(state: ReportMenuInteraction, groups: List<List<ReportMenuItem>>, placement: ReportMenuPlacement) {
    Box {
        ReportMenuTrigger(placement, glass = false, onClick = { if (state.requestOpen()) state.show() })
        OverlayDropdownPopup(
            entries = groups.map { group ->
                DropdownEntry(items = group.map { item ->
                    DropdownItem(
                        text = item.title,
                        enabled = item.enabled,
                        icon = { modifier -> Icon(imageVector = item.icon, contentDescription = null, modifier = modifier) },
                        onClick = { state.select(item.action) },
                    )
                })
            },
            show = state.expanded,
            onDismiss = state::dismiss,
            onDismissFinished = state::finishDismiss,
            maxHeight = null,
            dropdownColors = DropdownDefaults.dropdownColors(),
            renderInRootScaffold = true,
            collapseOnSelection = true,
        )
    }
}
