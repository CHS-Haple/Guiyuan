package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.basic.rememberTooltipState
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Help
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Shared OOBE/settings help anchor. Native tooltip and transform remain the owners of interaction. */
@Composable
internal fun AnchoredHelpButton(anchor: GlassPopupAnchor, label: String, popupShown: Boolean, onOpen: () -> Unit) {
    val tooltipState = rememberTooltipState()
    TooltipBox(text = label, state = tooltipState, enabled = !popupShown) {
            Box(
                modifier = Modifier.size(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                IconButton(
                    onClick = {
                        tooltipState.dismiss()
                        onOpen()
                    },
                    modifier = Modifier.size(32.dp).glassPopupAnchor(anchor, cornerRadius = 16.dp),
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                    cornerRadius = 16.dp,
                ) {
                    AnchoredHelpIcon(label, Modifier.glassPopupAnchorContent(anchor))
                }
            }
        }
}

@Composable
internal fun AnchoredHelpIcon(description: String?, modifier: Modifier = Modifier) {
    Icon(
        painter = rememberSymbolPainter(MiuixIcons.Symbol.Help),
        contentDescription = description,
        modifier = modifier.size(20.dp),
        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
    )
}
