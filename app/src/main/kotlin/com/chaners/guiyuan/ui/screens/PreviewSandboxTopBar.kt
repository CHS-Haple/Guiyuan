package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.ui.LocalTopBarProgressiveBlur
import com.chaners.guiyuan.ui.glass.GlassTopAppBar
import com.chaners.guiyuan.ui.glass.GlassTopBarBand
import com.chaners.guiyuan.ui.glass.GlassTopBarControls
import com.chaners.guiyuan.ui.glass.GlassTopBarScroll
import com.chaners.guiyuan.ui.glass.GlassTopBarTitle
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import com.chaners.guiyuan.ui.glass.GlassIconButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

internal data class SandboxTopBarFrame(
    val backdrop: LayerBackdrop?,
    val scrollBehavior: ScrollBehavior,
    val scrollState: ScrollState,
    val dockHeight: Dp,
)

internal data class SandboxTopBarActions(
    val dark: Boolean,
    val onBack: () -> Unit,
    val onToggleTheme: () -> Unit,
)

@Composable
internal fun PreviewSandboxTopBar(
    frame: SandboxTopBarFrame,
    actions: SandboxTopBarActions,
    onHeightChanged: (Int) -> Unit,
) {
    val backAction: @Composable () -> Unit = {
        SandboxTopBackAction(actions.onBack)
    }
    val barActions: @Composable RowScope.() -> Unit = {
        SandboxTopThemeAction(actions.dark, actions.onToggleTheme)
    }
    Box(Modifier.onSizeChanged { onHeightChanged(it.height) }) {
        GlassTopAppBar(
            title = GlassTopBarTitle(
                title = stringResource(R.string.home_preview_sandbox_title),
            ),
            scroll = GlassTopBarScroll(
                isContentScrolled = frame.scrollState.canScrollBackward,
                behavior = frame.scrollBehavior,
            ),
            band = GlassTopBarBand(
                progressiveBlur = LocalTopBarProgressiveBlur.current,
                backdrop = frame.backdrop,
                overhang = GlassTopAppBarDefaults.BandOverhang + frame.dockHeight,
            ),
            controls = GlassTopBarControls(
                navigationIcon = backAction,
                actions = barActions,
                unclippedNavigationIcon = true,
                unclippedActions = true,
            ),
        )
    }
}

@Composable
private fun SandboxTopBackAction(
    onBack: () -> Unit,
) {
    val layoutDirection = LocalLayoutDirection.current
    TooltipBox(text = stringResource(R.string.back)) {
        GlassIconButton(onClick = onBack) {
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronBackward),
                contentDescription = stringResource(R.string.back),
                modifier = Modifier.size(28.dp).graphicsLayer {
                    if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
                },
            )
        }
    }
}

@Composable
private fun RowScope.SandboxTopThemeAction(
    dark: Boolean,
    onToggleTheme: () -> Unit,
) {
    val title = stringResource(
        if (dark) R.string.home_preview_switch_light else R.string.home_preview_switch_dark,
    )
    val painter = painterResource(
        if (dark) R.drawable.ic_material_symbol_light_mode else R.drawable.ic_material_symbol_dark_mode,
    )
    TooltipBox(text = title) {
        GlassIconButton(onClick = onToggleTheme) {
            Image(
                painter = painter,
                contentDescription = title,
                modifier = Modifier.size(24.dp),
                colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.onSurface),
            )
        }
    }
}
