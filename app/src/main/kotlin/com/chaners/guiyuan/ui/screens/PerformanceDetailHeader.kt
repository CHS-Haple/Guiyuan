package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

@Composable
internal fun PerformanceDetailClose(progressive: Boolean, onDismiss: () -> Unit, back: Boolean = false) {
    val label = stringResource(if (back) R.string.back else R.string.performance_detail_close)
    Box(Modifier.padding(start = BottomSheetDefaults.insideMargin.width)) {
        TooltipBox(text = label) {
            val icon: @Composable () -> Unit = {
                Icon(painter = rememberSymbolPainter(if (back) MiuixIcons.Symbol.ChevronBackward else MiuixIcons.Symbol.Close1), contentDescription = label)
            }
            if (progressive) GlassIconButton(onClick = onDismiss, content = icon)
            else IconButton(onClick = onDismiss, content = icon)
        }
    }
}

@Composable
internal fun PerformanceDetailMore(
    progressive: Boolean,
    report: PerformanceReportActions,
    sheetBackdrop: Backdrop?,
    scrolled: Boolean,
    deletion: ReportMenuDeletion?,
) {
    Box(Modifier.padding(end = BottomSheetDefaults.insideMargin.width)) {
        PerformanceReportMenu(
            report = report,
            placement = if (progressive) ReportMenuPlacement.SHEET_GLASS else ReportMenuPlacement.SHEET_PLAIN,
            backdrop = sheetBackdrop,
            scrolled = scrolled,
            deletion = deletion,
        )
    }
}
