package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.ui.components.UiBackGlyph
import com.chaners.guiyuan.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

@Composable
internal fun PerformanceDetailClose(onDismiss: () -> Unit, back: Boolean = false) {
    val label = stringResource(if (back) R.string.back else R.string.performance_detail_close)
    Box(Modifier.padding(start = BottomSheetDefaults.insideMargin.width)) {
        TooltipBox(text = label) {
            GlassIconButton(onClick = onDismiss) {
                if (back) UiBackGlyph()
                else Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1, defaultSize = 28.dp),
                    contentDescription = label,
                )
            }
        }
    }
}

@Composable
internal fun PerformanceDetailMore(
    progressive: Boolean,
    report: PerfReportActions,
    sheetBackdrop: Backdrop?,
    scrolled: Boolean,
    deletion: ReportMenuDeletion?,
) {
    Box(Modifier.padding(end = BottomSheetDefaults.insideMargin.width)) {
        PerformanceReportMenu(
            report = report,
            placement = ReportMenuPlacement.SHEET,
            backdrop = sheetBackdrop,
            sheetFloating = progressive && scrolled,
            deletion = deletion,
        )
    }
}
