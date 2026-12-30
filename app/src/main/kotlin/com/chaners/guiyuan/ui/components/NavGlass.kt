package com.chaners.guiyuan.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.settings.NavStyle
import top.yukonga.miuix.kmp.basic.FloatingToolbarDefaults
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.squircle.rememberSquircleShape
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.getRoundedCorner

internal const val NAV_BLUR_RADIUS = 25f
internal const val NAV_BLEND_ALPHA = 0.6f

internal val NavStyle.requiresTextureBackdrop: Boolean
    get() = this == NavStyle.Blur || this == NavStyle.Glass

// Match MIUIX NavigationBarInsets for local layout and touch geometry; its value provider is internal.
@Composable
internal fun navigationBottomPadding(): Dp {
    val density = LocalDensity.current
    val cornerRadius = getRoundedCorner()
    val minimum = if (cornerRadius <= 0.dp) 21.dp else (cornerRadius * 0.38f).coerceIn(12.dp, 28.dp)
    val navigationBars = WindowInsets.navigationBars
    val cutout = WindowInsets.displayCutout
    val captionBar = WindowInsets.captionBar
    val caption = animateDpAsState(
        targetValue = with(density) { captionBar.getBottom(this).coerceAtLeast(0).toDp() },
        animationSpec = tween(durationMillis = 300),
        label = "navigationCaptionInset",
    )
    return with(density) {
        maxOf(minimum.roundToPx(), navigationBars.getBottom(this), cutout.getBottom(this), caption.value.roundToPx()).toDp()
    }
}

@Composable
internal fun Modifier.floatingNavBlur(
    backdrop: Backdrop,
): Modifier {
    val shape = rememberSquircleShape(RoundedCornerShape(FloatingToolbarDefaults.CornerRadius))
    return textureBlur(
        backdrop = backdrop,
        shape = shape,
        blurRadius = NAV_BLUR_RADIUS,
        colors =
            BlurDefaults.blurColors(
                blendColors =
                    listOf(
                        BlendColorEntry(
                            color =
                                MiuixTheme.colorScheme.surfaceContainer.copy(
                                    alpha = NAV_BLEND_ALPHA,
                                ),
                        ),
                    ),
            ),
    )
}
