package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import top.yukonga.miuix.kmp.basic.DropdownDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.popup.OverlayDropdownPopup
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

@Composable
internal fun PerformanceDetailClose(progressive: Boolean, onDismiss: () -> Unit) {
    val label = stringResource(R.string.performance_detail_close)
    Box(Modifier.padding(start = BottomSheetDefaults.insideMargin.width)) {
        TooltipBox(text = label) {
            val icon: @Composable () -> Unit = {
                Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1), contentDescription = label)
            }
            if (progressive) GlassIconButton(onClick = onDismiss, content = icon)
            else IconButton(onClick = onDismiss, content = icon)
        }
    }
}

/** Native overlay dismissal completes before launching Android file/share UI. */
@Composable
internal fun PerformanceDetailMore(progressive: Boolean, report: PerformanceReportActions) {
    val label = stringResource(R.string.performance_detail_more)
    var expanded by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val entries = listOf(DropdownEntry(items = listOf(
        DropdownItem(
            text = stringResource(R.string.performance_export),
            enabled = report.enabled,
            icon = { modifier ->
                Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Download), contentDescription = null, modifier = modifier)
            },
            onClick = { pending = report.onExport },
        ),
        DropdownItem(
            text = stringResource(R.string.performance_share),
            enabled = report.enabled,
            icon = { modifier ->
                Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.Share), contentDescription = null, modifier = modifier)
            },
            onClick = { pending = report.onShare },
        ),
    )))
    Box(Modifier.padding(end = BottomSheetDefaults.insideMargin.width)) {
        TooltipBox(text = label) {
            val icon: @Composable () -> Unit = {
                Icon(painter = rememberSymbolPainter(MiuixIcons.Symbol.More), contentDescription = label)
            }
            val open = { if (!expanded) { pending = null; expanded = true } }
            if (progressive) GlassIconButton(onClick = open, content = icon)
            else IconButton(onClick = open, content = icon)
        }
        OverlayDropdownPopup(
            entries = entries,
            show = expanded,
            onDismiss = { expanded = false },
            onDismissFinished = {
                val action = pending
                pending = null
                action?.invoke()
            },
            maxHeight = null,
            dropdownColors = DropdownDefaults.dropdownColors(),
            renderInRootScaffold = true,
            collapseOnSelection = true,
        )
    }
}
