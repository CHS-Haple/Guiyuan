package com.chaners.guiyuan.ui.screens

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import com.chaners.guiyuan.ui.glass.GlassIconButton
import com.chaners.guiyuan.ui.glass.GlassIconDropdownMenu
import com.chaners.guiyuan.ui.glass.glassPopupAnchor
import com.chaners.guiyuan.ui.glass.glassPopupAnchorContent
import com.chaners.guiyuan.ui.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.PopupLayout

/** Root-hosted OS4 toolbar menu; the upstream transform owns both menu motion and Back. */
@Composable
internal fun Os4CascadingMenu(
    entries: List<DropdownEntry>,
    collapseOnSelection: Boolean = true,
    horizontalAlignment: Alignment.Horizontal = Alignment.End,
    content: @Composable () -> Unit,
) {
    val backdrop = LocalGlassBackdrop.current
    val haptic = LocalHapticFeedback.current
    val anchor = rememberGlassPopupAnchor()
    val state = remember { ReportMenuInteraction() }
    DisposableEffect(state) { onDispose { state.retire() } }
    val menuEntries = if (collapseOnSelection) entries.map { entry ->
        entry.copy(items = entry.items.map { deferredMenuItem(it, state) })
    } else entries
    GlassIconButton(
        onClick = {
            if (state.expanded) state.dismiss()
            else if (state.requestOpen()) haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        },
        backdrop = backdrop,
        modifier = Modifier.glassPopupAnchor(anchor, cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2, floating = true),
    ) {
        Box(Modifier.glassPopupAnchorContent(anchor)) { content() }
    }

    if (state.mounted.value) {
        PopupLayout(
            visible = state.mounted,
            enableWindowDim = false,
            enableBackHandler = false,
            enableTouchBlocking = state.expanded,
            enterTransition = EnterTransition.None,
            exitTransition = ExitTransition.None,
            renderInRootScaffold = true,
        ) {
            Box(Modifier.fillMaxSize()) {
                LaunchedEffect(Unit) {
                    // Record the opening request before publishing its visible state.
                    state.show()
                }
                GlassIconDropdownMenu(
                    show = state.expanded,
                    opened = state.opened,
                    onDismissRequest = state::dismiss,
                    anchor = anchor,
                    anchorContent = content,
                    entries = menuEntries,
                    backdrop = backdrop,
                    collapseOnSelection = collapseOnSelection,
                    horizontalAlignment = horizontalAlignment,
                    onDismissFinished = state::finishDismiss,
                )
            }
        }
    }
}

/** Keep the anchor mounted until the MIUIX cascade has completely closed. */
private fun deferredMenuItem(item: DropdownItem, state: ReportMenuInteraction): DropdownItem =
    item.copy(
        children = item.children?.map { deferredMenuItem(it, state) },
        onClick = item.onClick?.let { action -> { state.select(action) } },
    )
