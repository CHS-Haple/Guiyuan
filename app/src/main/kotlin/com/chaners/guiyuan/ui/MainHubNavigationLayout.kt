package com.chaners.guiyuan.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import com.chaners.guiyuan.settings.Appearance
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import com.chaners.guiyuan.settings.NavStyle
import com.chaners.guiyuan.ui.components.liquid.rememberLiquidNavBackdrop
import com.chaners.guiyuan.ui.components.requiresTextureBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Material and available window geometry only; pager and rail state remain hub-owned. */
internal data class HubNavigationLayout(
    val glassNavigation: Boolean,
    val miuixBackdrop: LayerBackdrop?,
    val navBackdrop: LayerBackdrop?,
    val liquidBackdrop: LayerBackdrop?,
    val railBackdrop: LayerBackdrop?,
    val useGlassRail: Boolean,
    val useNativeRail: Boolean,
    val railContentWidth: Dp,
)

@Composable
internal fun rememberHubNavigationLayout(appearance: Appearance): HubNavigationLayout {
    val shaderSupported = isRuntimeShaderSupported()
    val glassNavigation = appearance.navEnabled && appearance.navStyle == NavStyle.Glass
    val miuixMaterialActive =
        appearance.navEnabled &&
            appearance.navStyle.requiresTextureBackdrop &&
            shaderSupported
    val liquidMaterialActive =
        appearance.navEnabled &&
            appearance.navStyle == NavStyle.Liquid &&
            shaderSupported
    val surfaceColor = MiuixTheme.colorScheme.surface
    // The root dialog needs a clean page source even with native/hidden navigation.
    val miuixBackdrop =
        if (shaderSupported) {
            rememberLayerBackdrop(onDrawUnderlay = { drawRect(surfaceColor) })
        } else {
            null
        }
    val navBackdrop = miuixBackdrop.takeIf { miuixMaterialActive }
    // Reserve the rail's physical panel width and margins plus a usable phone-width page.
    // Use the actual window, not orientation or device classification, for foldable/split-screen.
    val railSafePadding = WindowInsets.systemBars
        .union(WindowInsets.captionBar)
        .union(WindowInsets.displayCutout)
        .asPaddingValues()
    val railStartInset = railSafePadding.calculateStartPadding(LocalLayoutDirection.current)
    val railEndInset = railSafePadding.calculateEndPadding(LocalLayoutDirection.current)
    val railTopInset = railSafePadding.calculateTopPadding()
    val railBottomInset = railSafePadding.calculateBottomPadding()
    val railVerticalInsets = railTopInset + railBottomInset
    val railContentWidth = GlassNavigationRailDefaults.ExpandedWidth +
        GlassNavigationRailDefaults.Margin * 2 + railStartInset
    val liquidBackdrop =
        if (liquidMaterialActive) rememberLiquidNavBackdrop(surfaceColor) else null
    val railBackdrop = if (glassNavigation) navBackdrop else liquidBackdrop
    // The Glass rail owns geometry; Liquid changes only its material.
    val useGlassRail = railBackdrop != null && canPlaceGlassRail(
        LocalWindowInfo.current.containerDpSize, railStartInset, railEndInset, railVerticalInsets,
    )
    val useNativeRail = useNativeRailFor(
        appearance = appearance,
        glassBackdropAvailable = navBackdrop != null || liquidBackdrop != null,
        window = LocalWindowInfo.current.containerDpSize,
        safePadding = railSafePadding,
        direction = LocalLayoutDirection.current,
    )
    return HubNavigationLayout(
        glassNavigation, miuixBackdrop, navBackdrop, liquidBackdrop, railBackdrop,
        useGlassRail, useNativeRail, railContentWidth,
    )
}
