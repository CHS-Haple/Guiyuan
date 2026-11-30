package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.RichTooltipBox
import top.yukonga.miuix.kmp.basic.rememberTooltipState
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.symbol.Help
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

internal data class GuidePermissionDisplay(
    @DrawableRes val iconRes: Int,
    val title: String,
    val status: String,
    val purpose: String,
    val checked: Boolean,
    val guidance: String? = null,
)

@Composable
internal fun GuidePermissionItem(display: GuidePermissionDisplay) {
    BasicComponent(
        startAction = { SemanticLeadingIcon(iconRes = display.iconRes) },
        endActions = { GuidePermissionStatus(display.checked, display.status) },
    ) {
        GuidePermissionTitle(display)
    }
}

@Composable
private fun GuidePermissionStatus(checked: Boolean, status: String) {
    if (checked) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok, weight = SymbolWeights.Max),
            contentDescription = status,
            modifier = Modifier.size(26.dp),
            tint = MiuixTheme.colorScheme.primary,
        )
    } else {
        Text(
            text = status,
            style = MiuixTheme.textStyles.body2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun GuidePermissionTitle(display: GuidePermissionDisplay) {
    val detailsLabel = stringResource(R.string.guide_permission_details)
    val tooltipState = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    val guidanceLabel = stringResource(R.string.guide_guidance_label)
    val explanation = display.guidance?.let { "${display.purpose}\n\n$guidanceLabel\n$it" } ?: display.purpose
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = display.title,
            modifier = Modifier.weight(1f, fill = false),
            style = MiuixTheme.textStyles.headline1.copy(fontWeight = FontWeight.Medium),
            color = MiuixTheme.colorScheme.onBackground,
        )
        RichTooltipBox(
            text = explanation,
            title = stringResource(R.string.guide_purpose_label),
            state = tooltipState,
            enabled = false,
        ) {
            Box(
                modifier = Modifier.size(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                IconButton(
                    onClick = {
                        if (tooltipState.isVisible) tooltipState.dismiss()
                        else scope.launch { tooltipState.show() }
                    },
                    modifier = Modifier.size(32.dp),
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                    cornerRadius = 16.dp,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Help),
                        contentDescription = detailsLabel,
                        modifier = Modifier.size(20.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    )
                }
            }
        }
    }
}
