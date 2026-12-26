package com.chaners.guiyuan.ui.screens

import top.yukonga.miuix.kmp.squircle.rememberSquircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.glass.GlassMotion
import com.chaners.guiyuan.ui.glass.glassOnActionBar
import com.chaners.guiyuan.ui.glass.glassShadow
import top.yukonga.miuix.kmp.material.withUnderlayBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.chaners.guiyuan.ui.glass.actionBarUnderlayMaterial

/** The search geometry stays fixed while only the surface transitions with page overlap. */
@Composable
internal fun Os4SearchSurface(
    backdrop: Backdrop?,
    materialProgress: State<Float>,
    pressed: State<Boolean>? = null,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val pressTransition = pressed?.let { updateTransition(it.value, label = "os4SearchPress") }
    val iconAlpha = pressTransition?.animateFloat(
        transitionSpec = { if (targetState) GlassMotion.pressDown() else GlassMotion.pressUp() },
        label = "os4SearchPressContent",
    ) { if (it) GlassTopAppBarDefaults.PressedContentAlpha else 1f }
    val overlayAlpha = pressTransition?.animateFloat(
        transitionSpec = { if (targetState) GlassMotion.pressDown() else GlassMotion.pressUp() },
        label = "os4SearchPressOverlay",
    ) { if (it) 1f else 0f }
    val pressedOverlay = GlassTopAppBarDefaults.buttonPressedOverlay()
    val shape = rememberSquircleShape(remember { GlassShape(GlassSearchOverlayDefaults.BarHeight / 2) })
    val underlayMaterial = actionBarUnderlayMaterial()
    val material = GlassSearchOverlayDefaults.material().withUnderlayBlur(underlayMaterial)
    val glassAvailable = backdrop != null && isRuntimeShaderSupported()
    val showGlass = remember(materialProgress) { derivedStateOf { materialProgress.value > 0.001f } }
    Box(
        modifier = modifier
            .glassShadow(shape, GlassSearchOverlayDefaults.shadow()) {
                if (glassAvailable) materialProgress.value else 0f
            }
            .clip(shape),
    ) {
        Box(Modifier.matchParentSize().background(MiuixTheme.colorScheme.surfaceContainerHigh))
        if (glassAvailable && backdrop != null && showGlass.value) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = materialProgress.value.coerceIn(0f, 1f) }
                    .glassOnActionBar(
                        backdrop = backdrop,
                        shape = shape,
                        alpha = 1f,
                        material = material,
                        underlayMaterial = underlayMaterial,
                        stroke = GlassSearchOverlayDefaults.stroke(),
                    ),
            )
        }
        if (overlayAlpha != null) {
            Box(
                Modifier.matchParentSize().clip(shape).drawBehind {
                    drawRect(pressedOverlay.copy(alpha = pressedOverlay.alpha * overlayAlpha.value.coerceIn(0f, 1f)))
                },
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = iconAlpha?.value?.coerceIn(0f, 1f) ?: 1f },
            content = content,
        )
    }
}
