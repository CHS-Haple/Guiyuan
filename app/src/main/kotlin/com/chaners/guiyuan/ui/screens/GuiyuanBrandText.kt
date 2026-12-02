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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import com.chaners.guiyuan.BuildConfig
import com.chaners.guiyuan.R
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class BrandTextRole(
    val liftScaleX: Float,
    val liftScaleY: Float,
    val liftTranslation: Dp,
) {
    Name(0.055f, 0.035f, 7.dp),
    Version(0.045f, 0.025f, 5.dp),
    Completion(0.045f, 0.025f, 5.dp),
}

internal data class BrandTextWave(
    val animation: Animatable<Float, AnimationVector1D>,
    val phase: Float,
)

/** About-only collapse geometry; guide text has neither collapse nor bottom reporting. */
internal data class BrandTextCollapse(
    val progress: Float,
    val onBottom: (Float) -> Unit,
)

@Composable
private fun BrandTextRole.label(): String = when (this) {
    BrandTextRole.Name -> stringResource(R.string.product_name)
    BrandTextRole.Version -> "v${BuildConfig.VERSION_NAME}-${BuildConfig.BUILD_ID}"
    BrandTextRole.Completion -> stringResource(R.string.guide_done_title)
}

@Composable
private fun BrandTextRole.typography(): TextStyle = when (this) {
    BrandTextRole.Name -> MiuixTheme.textStyles.main.copy(
        fontSize = 40.sp, fontWeight = FontWeight.ExtraBold,
    )
    BrandTextRole.Version -> MiuixTheme.textStyles.body2
    BrandTextRole.Completion -> MiuixTheme.textStyles.title2
}

@Composable
internal fun GuiyuanBrandText(
    role: BrandTextRole,
    wave: BrandTextWave,
    modifier: Modifier = Modifier,
    effectModifier: Modifier = Modifier,
    collapse: BrandTextCollapse? = null,
) {
    Text(
        text = role.label(),
        modifier = modifier.brandTextMotion(role, wave, collapse)
            .then(effectModifier),
        style = role.typography(),
        textAlign = TextAlign.Center,
        color = if (role == BrandTextRole.Name) MiuixTheme.colorScheme.onBackground
            else MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

@Composable
private fun Modifier.brandTextMotion(
    role: BrandTextRole,
    wave: BrandTextWave,
    collapse: BrandTextCollapse?,
): Modifier {
    val diameter = with(LocalDensity.current) { IdentityMarkSize.toPx() }
    val accent = MiuixTheme.colorScheme.primary
    val glint = brandWaveGlintColor(MiuixTheme.colorScheme.surface, accent)
    var distance by remember { mutableFloatStateOf(0f) }
    return onGloballyPositioned { coords ->
        collapse?.onBottom?.invoke(coords.positionInWindow().y + coords.size.height)
        val measured = coords.positionInParent().y + coords.size.height / 2f - diameter / 2f
        if (distance != measured) distance = measured
    }.graphicsLayer {
        val lift = waveLift(wave.animation.value, distance, diameter, wave.phase)
        val progress = collapse?.progress ?: 0f
        val collapseScale = 1f - progress * 0.05f
        alpha = 1f - progress
        compositingStrategy = if (wave.animation.isRunning) CompositingStrategy.Offscreen
        else CompositingStrategy.Auto
        scaleX = collapseScale * (1f + lift * role.liftScaleX)
        scaleY = collapseScale * (1f + lift * role.liftScaleY)
        translationY = -lift * role.liftTranslation.toPx()
    }.waveGlint(wave.animation, distance, diameter, wave.phase, glint, accent)
}
