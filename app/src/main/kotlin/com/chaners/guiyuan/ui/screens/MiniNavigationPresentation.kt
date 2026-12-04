package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chaners.guiyuan.ui.components.liquid.LiquidNavEntranceState
import com.chaners.guiyuan.settings.Appearance
import com.chaners.guiyuan.settings.NavStyle

/** The preview holds its outgoing visual until the native Glass hide spring settles. */
internal class MiniNavigationPresentation(
    val style: NavStyle,
    val enabled: Boolean,
    val entrance: LiquidNavEntranceState = LiquidNavEntranceState(initiallyVisible = false),
) {
    fun usesGlassMotion(shaderSupported: Boolean): Boolean = shaderSupported && enabled &&
        (style == NavStyle.Glass || style == NavStyle.Liquid)
}

/** Single animation writer for entrance, style-switch exit, and interruption recovery. */
@Composable
internal fun rememberMiniNavigationPresentation(
    appearance: Appearance,
    shaderSupported: Boolean,
): MiniNavigationPresentation {
    val lifecycleOwner = LocalLifecycleOwner.current
    var presented by remember {
        mutableStateOf(MiniNavigationPresentation(appearance.navStyle, appearance.navEnabled))
    }
    LaunchedEffect(appearance.navStyle, appearance.navEnabled, shaderSupported, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Start when the route reaches the foreground, not after its spring fully
            // settles. The visit key prevents reuse after an interrupted pop/push.
            val previous = presented
            if (previous.style != appearance.navStyle || previous.enabled != appearance.navEnabled) {
                if (previous.usesGlassMotion(shaderSupported)) previous.entrance.exit()
                presented = MiniNavigationPresentation(appearance.navStyle, appearance.navEnabled)
                // Allow the replacement material to mount before its entrance starts.
                withFrameNanos { }
            }
            if (presented.usesGlassMotion(shaderSupported)) presented.entrance.enter()
        }
    }
    return presented
}
