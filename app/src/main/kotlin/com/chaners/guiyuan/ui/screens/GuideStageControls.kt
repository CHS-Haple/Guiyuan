package com.chaners.guiyuan.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.glass.GlassMotion

internal object GuideActionDefaults {
    val MaxWidth = 336.dp
    val MinHeight = 50.dp
    val BottomSpacing = 44.dp
    val ActionGap = 12.dp
}

@Composable
internal fun GuideStageHeading(step: Int) {
    val title = when (step) {
        1 -> stringResource(R.string.guide_permissions_title)
        2 -> stringResource(R.string.guide_privacy_title)
        else -> stringResource(R.string.guide_basic_title)
    }
    val illustration = when (step) {
        1 -> R.drawable.ic_material_symbol_security
        2 -> R.drawable.ic_material_symbol_balance
        else -> R.drawable.ic_material_symbol_settings
    }
    TaskStageHeading(title, illustration)
}

@Composable
internal fun TaskStageHeading(title: String, illustration: Int, summary: String? = null) {
    TaskStageHeading(title, painterResource(illustration), summary)
}

@Composable
internal fun TaskStageHeading(title: String, illustration: Painter, summary: String? = null) {
    Spacer(Modifier.height(10.dp))
    Box(
        modifier = Modifier.fillMaxWidth().height(82.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = illustration,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MiuixTheme.colorScheme.primary,
        )
    }
    Spacer(Modifier.height(8.dp))
    Box(
        modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            modifier = Modifier.semantics { heading() },
            style = MiuixTheme.textStyles.title1.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
            color = MiuixTheme.colorScheme.onBackground,
        )
    }
    if (summary != null) {
        Spacer(Modifier.height(4.dp))
        Text(
            text = summary,
            modifier = Modifier.fillMaxWidth(),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
    }
    Spacer(Modifier.height(30.dp))
}

@Composable
internal fun GuideStageContinueButton(
    step: Int,
    canContinue: Boolean,
    showSecondary: Boolean,
    onContinue: () -> Unit,
) {
    TaskStageButton(
        text = stringResource(if (step == 2) R.string.guide_agree_continue else R.string.guide_continue),
        enabled = canContinue,
        primary = !showSecondary,
        onClick = onContinue,
    )
}

@Composable
internal fun TaskStageButton(
    text: String,
    enabled: Boolean = true,
    primary: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    TextButton(
        text = text,
        modifier = modifier.widthIn(max = GuideActionDefaults.MaxWidth).fillMaxWidth().heightIn(min = GuideActionDefaults.MinHeight),
        textStyle = MiuixTheme.textStyles.button,
        colors = if (primary) ButtonDefaults.textButtonColorsPrimary() else ButtonDefaults.textButtonColors(),
        enabled = enabled,
        onClick = onClick,
    )
}

/** Shared action geometry; the caller owns its window-inset boundary. */
@Composable
internal fun TaskStageFooter(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth()
            .padding(top = GuideActionDefaults.ActionGap, bottom = GuideActionDefaults.BottomSpacing),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(GuideActionDefaults.ActionGap),
        content = content,
    )
}

/** Scaffold bottom bars, unlike the OOBE content column, own their bottom window insets. */
@Composable
internal fun PerformanceStageFooter(content: @Composable ColumnScope.() -> Unit) {
    TaskStageFooter(
        modifier = Modifier.background(MiuixTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal = 12.dp)
            .animateContentSize(GlassMotion.default()),
        content = content,
    )
}

/** The label, enablement and callback belong to the same stage action. */
internal data class TaskStageAction(
    val text: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
)

/** Equal-width actions if both native button labels fit; otherwise retain full-size vertical actions. */
@Composable
internal fun TaskStageActionPair(
    secondary: TaskStageAction,
    primary: TaskStageAction,
) {
    val style = MiuixTheme.textStyles.button
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val margin = ButtonDefaults.InsideMargin
    val horizontalPadding = margin.calculateLeftPadding(direction) + margin.calculateRightPadding(direction)
    val requiredWidth = with(density) {
        maxOf(
            measurer.measure(secondary.text, style = style, maxLines = 1, softWrap = false).size.width,
            measurer.measure(primary.text, style = style, maxLines = 1, softWrap = false).size.width,
        ).toDp() + horizontalPadding
    }
    BoxWithConstraints(Modifier.widthIn(max = GuideActionDefaults.MaxWidth).fillMaxWidth()) {
        val halfWidth = (maxWidth - GuideActionDefaults.ActionGap) / 2
        if (halfWidth >= maxOf(requiredWidth, ButtonDefaults.MinWidth)) {
            Row(horizontalArrangement = Arrangement.spacedBy(GuideActionDefaults.ActionGap)) {
                TaskStageButton(secondary.text, enabled = secondary.enabled, primary = false, modifier = Modifier.weight(1f), onClick = secondary.onClick)
                TaskStageButton(primary.text, enabled = primary.enabled, modifier = Modifier.weight(1f), onClick = primary.onClick)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(GuideActionDefaults.ActionGap)) {
                TaskStageButton(primary.text, enabled = primary.enabled, onClick = primary.onClick)
                TaskStageButton(secondary.text, enabled = secondary.enabled, primary = false, onClick = secondary.onClick)
            }
        }
    }
}
