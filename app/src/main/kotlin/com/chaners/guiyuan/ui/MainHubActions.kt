package com.chaners.guiyuan.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.LiquidMode
import com.chaners.guiyuan.ui.components.liquid.LiquidNavSpec
import com.chaners.guiyuan.ui.components.liquid.LiquidNavPressLink
import com.chaners.guiyuan.ui.components.liquid.LiquidFeedbackSpec
import com.chaners.guiyuan.ui.components.liquid.liquidRailSurface
import com.chaners.guiyuan.ui.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconButton as UpstreamGlassIconButton
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

/** Match the independent action icon size in MIUIX's GlassPage example. */
private val NavigationActionIconSize = 28.dp

/** Both page actions share one callback owner and the same busy-state checks. */
internal class NavigationActionSurface(
    val backdrop: Backdrop,
    val liquidMode: LiquidMode?,
    val dark: Boolean,
    val size: Dp,
)

internal class NavigationActionControls(
    val hotReloadEnabled: Boolean,
    val hotReloadInProgress: Boolean,
    val onHotReload: () -> Unit,
    val onSearch: () -> Unit,
) {
    // Button and touch extension share one action callback without another writer.
    fun callbackFor(action: NavigationAction): () -> Unit = when (action) {
        NavigationAction.HotReload -> onHotReload
        NavigationAction.Search -> onSearch
    }
}

/** One presentation for both optical surfaces, derived from the same live controls. */
private data class NavigationActionPresentation(
    val label: String,
    val icon: VariableSymbol,
    val enabled: Boolean,
    val holdDown: Boolean,
    val onClick: () -> Unit,
) {
    @Composable
    fun IconContent(enabledTint: Color) {
        Icon(
            painter = rememberSymbolPainter(icon, defaultSize = NavigationActionIconSize),
            contentDescription = label,
            tint = if (enabled) enabledTint else MiuixTheme.colorScheme.disabledOnSecondaryVariant,
        )
    }
}

/**
 * OS4 Liquid keeps its own optical surface and interaction; MIUIX owns action layout/transition.
 * This is a separate button, never another destination or a second pager writer.
 */
@Composable
private fun LiquidNavigationAction(
    surface: NavigationActionSurface,
    mode: LiquidMode,
    presentation: NavigationActionPresentation,
    pressLink: LiquidNavPressLink?,
    interactive: Boolean,
) {
    val holdDown = presentation.holdDown
    val direction = LocalLayoutDirection.current
    val interactionSource = remember { MutableInteractionSource() }
    val pointerPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pointerPressed || holdDown) 0.9f else 1f,
        // Follow the published MIUIX floating action's press/release timing,
        // retaining Guiyuan's Liquid surface rather than its primary-tinted material.
        animationSpec = GlassMotion.springOf(
            damping = 1f, response = if (pointerPressed || holdDown) 0.15f else 0.3f,
        ),
        label = "liquidNavigationActionPressScale",
    )
    Box(
        modifier = Modifier
            // The bottom action follows the shared 54dp navigation height; Rails supply their own size.
            .size(surface.size)
            .then(
                if (pressLink != null) Modifier.offset {
                    // Read the same lens, panel and drag frame as the nav bar;
                    // the link owns no extra animation or gesture writer.
                    val offset = pressLink.actionOffsetX(
                        LiquidFeedbackSpec.PressedPanelGrowth.toPx(),
                        LiquidNavSpec.contentPadding.toPx(), direction,
                    )
                    IntOffset(offset.roundToInt(), 0)
                } else Modifier
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .dropShadow(
                shape = CircleShape,
                shadow = Shadow(
                    radius = LiquidNavSpec.shadowRadius,
                    color = Color.Black,
                    alpha = if (surface.dark) 0.20f else 0.10f,
                ),
            )
            .liquidRailSurface(surface.backdrop, CircleShape, mode)
            .clickable(
                enabled = interactive && presentation.enabled && !holdDown,
                interactionSource = interactionSource,
                indication = null,
                onClick = presentation.onClick,
            )
            .semantics { role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        presentation.IconContent(MiuixTheme.colorScheme.onBackground)
    }
}

/** The one navigation action slot is shared by Home and Features. */
@Composable
internal fun NavigationTrailingAction(
    action: NavigationAction,
    surface: NavigationActionSurface,
    controls: NavigationActionControls,
    pressLink: LiquidNavPressLink? = null,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
) {
    val reload = action == NavigationAction.HotReload
    val presentation = NavigationActionPresentation(
        label = stringResource(if (reload) R.string.hot_reload else R.string.feature_search),
        icon = if (reload) MiuixIcons.Symbol.Refresh else MiuixIcons.Symbol.Search,
        enabled = !reload || controls.hotReloadEnabled,
        holdDown = reload && controls.hotReloadInProgress,
        onClick = controls.callbackFor(action),
    )
    TooltipBox(text = presentation.label, modifier = modifier) {
        val mode = surface.liquidMode
        if (mode != null) {
            LiquidNavigationAction(
                surface = surface,
                mode = mode,
                presentation = presentation,
                pressLink = pressLink,
                interactive = interactive,
            )
        } else {
            val content: @Composable () -> Unit = {
                presentation.IconContent(MiuixTheme.colorScheme.onSurface)
            }
            if (reload) {
                GlassIconButton(
                    onClick = { if (presentation.enabled && !presentation.holdDown) presentation.onClick() },
                    backdrop = surface.backdrop,
                    size = surface.size,
                    enabled = presentation.enabled,
                    holdDownState = presentation.holdDown,
                    content = content,
                )
            } else {
                UpstreamGlassIconButton(
                    onClick = presentation.onClick,
                    backdrop = surface.backdrop,
                    size = surface.size,
                    content = content,
                )
            }
        }
    }
}
