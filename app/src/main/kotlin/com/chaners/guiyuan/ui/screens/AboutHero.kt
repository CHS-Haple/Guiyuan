package com.chaners.guiyuan.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun rememberBrandLogoBlend(): List<BlendColorEntry> {
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    return remember(isDark) {
        if (isDark) {
            listOf(
                BlendColorEntry(Color(0xe6a1a1a1), BlurBlendMode.ColorDodge),
                BlendColorEntry(Color(0x4de6e6e6), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xff1af500), BlurBlendMode.Lab),
            )
        } else {
            listOf(
                BlendColorEntry(Color(0xcc4a4a4a), BlurBlendMode.ColorBurn),
                BlendColorEntry(Color(0xff4f4f4f), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xff1af200), BlurBlendMode.Lab),
            )
        }
    }
}


private val AboutHeroTopGap = 92.dp

internal class AboutHeroWave(val pressMotion: MarkPressMotion) {
    val animation = Animatable(0f)
    var phase by mutableFloatStateOf(0f)
}

internal data class AboutHeroMotion(
    val active: Boolean,
    val versionProgress: Float,
    val nameProgress: Float,
    val iconProgress: Float,
)

/** Geometry feedback remains owned by AboutScreen's list and foreground clipping. */
internal data class AboutHeroMeasurements(
    val onHeight: (Dp) -> Unit,
    val onIconBottom: (Float) -> Unit,
    val onNameBottom: (Float) -> Unit,
    val onVersionBottom: (Float) -> Unit,
)

internal fun aboutHeroBlur(
    backdrop: LayerBackdrop?,
    logoBlend: List<BlendColorEntry>,
): Modifier = if (backdrop == null) Modifier else Modifier.textureBlur(
    backdrop = backdrop,
    shape = RoundedCornerShape(0.dp),
    blurRadius = 150f,
    colors = BlurColors(blendColors = logoBlend),
    contentBlendMode = BlendMode.DstIn,
)

// The ripple belongs to the page background, not the clipped mark/text foreground.
// Keep the same center and collapse geometry without shrinking its canvas to the mark.
@Composable
internal fun AboutHeroRipple(
    topPadding: Dp,
    ripple: AboutHeroWave,
    iconProgress: Float,
    blur: Modifier,
) {
    if (!ripple.animation.isRunning || iconProgress >= 1f) return
    Box(
        modifier = Modifier.fillMaxWidth()
            .padding(top = topPadding + AboutHeroTopGap)
            .height(IdentityMarkSize),
        contentAlignment = Alignment.Center,
    ) {
        IdentityMarkWave(
            wave = ripple.animation,
            wavePhase = ripple.phase,
            effectModifier = blur,
            modifier = Modifier.graphicsLayer {
                alpha = 1f - iconProgress
                val scale = (1f - iconProgress * 0.05f) * ripple.pressMotion.scale.value
                scaleX = scale
                scaleY = scale
            },
        )
    }
}

@Composable
internal fun AboutHero(
    topPadding: Dp,
    blur: Modifier,
    ripple: AboutHeroWave,
    motion: AboutHeroMotion,
    measurements: AboutHeroMeasurements,
) {
    val density = LocalDensity.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = topPadding + AboutHeroTopGap)
            .onSizeChanged { size -> measurements.onHeight(with(density) { size.height.toDp() }) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AboutHeroMark(
            ripple = ripple,
            blur = blur,
            motion = motion,
            onBottom = measurements.onIconBottom,
        )
        GuiyuanBrandText(
            role = BrandTextRole.Name,
            wave = ripple.animation,
            phase = ripple.phase,
            modifier = Modifier.padding(top = 12.dp, bottom = 5.dp),
            effectModifier = blur,
            collapseProgress = motion.nameProgress,
            onBottom = measurements.onNameBottom,
        )
        GuiyuanBrandText(
            role = BrandTextRole.Version,
            wave = ripple.animation,
            phase = ripple.phase,
            modifier = Modifier.fillMaxWidth(),
            collapseProgress = motion.versionProgress,
            onBottom = measurements.onVersionBottom,
        )
    }
}

@Composable
private fun AboutHeroMark(
    ripple: AboutHeroWave,
    blur: Modifier,
    motion: AboutHeroMotion,
    onBottom: (Float) -> Unit,
) {
    val size = IdentityMarkSize
    val active = motion.active && motion.iconProgress < 1f
    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                alpha = 1f - motion.iconProgress
                scaleX = 1f - motion.iconProgress * 0.05f
                scaleY = 1f - motion.iconProgress * 0.05f
            }
            .onGloballyPositioned { coords ->
                onBottom(coords.positionInWindow().y + coords.size.height)
            },
        contentAlignment = Alignment.Center,
    ) {
        GuiyuanAnimatedIdentityMark(
            wave = ripple.animation,
            wavePhase = ripple.phase,
            onWaveRelease = { ripple.phase = it },
            interactive = active,
            active = active,
            effectModifier = blur,
            renderWave = false,
            pressMotion = ripple.pressMotion,
        )
    }
}

