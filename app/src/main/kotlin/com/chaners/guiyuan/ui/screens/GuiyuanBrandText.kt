package com.chaners.guiyuan.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chaners.guiyuan.BuildConfig
import com.chaners.guiyuan.R
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class BrandTextRole {
    Name,
    Version,
    Completion,
}

@Composable
internal fun GuiyuanBrandText(
    role: BrandTextRole,
    wave: Animatable<Float, AnimationVector1D>,
    phase: Float,
    modifier: Modifier = Modifier,
    effectModifier: Modifier = Modifier,
    collapseProgress: Float = 0f,
    onBottom: ((Float) -> Unit)? = null,
) {
    val diameter = with(LocalDensity.current) { IdentityMarkSize.toPx() }
    val accent = MiuixTheme.colorScheme.primary
    val glint = brandWaveGlintColor(MiuixTheme.colorScheme.surface, accent)
    val isName = role == BrandTextRole.Name
    val text = when (role) {
        BrandTextRole.Name -> stringResource(R.string.product_name)
        BrandTextRole.Version -> "v${BuildConfig.VERSION_NAME}-${BuildConfig.BUILD_ID}"
        BrandTextRole.Completion -> stringResource(R.string.guide_done_title)
    }
    val style = when (role) {
        BrandTextRole.Name -> MiuixTheme.textStyles.main.copy(
            fontSize = 40.sp, fontWeight = FontWeight.ExtraBold,
        )
        BrandTextRole.Version -> MiuixTheme.textStyles.body2
        BrandTextRole.Completion -> MiuixTheme.textStyles.title2
    }
    var distance by remember { mutableFloatStateOf(0f) }
    Text(
        text = text,
        modifier = modifier
            .onGloballyPositioned { coords ->
                onBottom?.invoke(coords.positionInWindow().y + coords.size.height)
                val measured = coords.positionInParent().y + coords.size.height / 2f - diameter / 2f
                if (distance != measured) distance = measured
            }
            .graphicsLayer {
                val lift = waveLift(wave.value, distance, diameter, phase)
                val collapseScale = 1f - collapseProgress * 0.05f
                alpha = 1f - collapseProgress
                compositingStrategy = if (wave.isRunning) CompositingStrategy.Offscreen
                else CompositingStrategy.Auto
                scaleX = collapseScale * (1f + lift * (if (isName) 0.055f else 0.045f))
                scaleY = collapseScale * (1f + lift * (if (isName) 0.035f else 0.025f))
                translationY = -lift * (if (isName) 7.dp else 5.dp).toPx()
            }
            .waveGlint(wave, distance, diameter, phase, glint, accent)
            .then(effectModifier),
        style = style,
        textAlign = TextAlign.Center,
        color = if (isName) MiuixTheme.colorScheme.onBackground
            else MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}
