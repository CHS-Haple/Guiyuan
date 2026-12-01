package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import top.yukonga.miuix.kmp.basic.TooltipBox
import top.yukonga.miuix.kmp.basic.rememberTooltipState
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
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

// Keep the last explanation through the native closing transition.
internal class GuidePermissionHelp(val anchors: Map<Int, GlassPopupAnchor>) {
    var display by mutableStateOf<GuidePermissionDisplay?>(null)
        private set
    var show by mutableStateOf(false)
        private set

    fun open(value: GuidePermissionDisplay) {
        display = value
        show = true
    }

    fun dismiss() {
        show = false
    }
}

@Composable
internal fun rememberGuidePermissionHelp(): GuidePermissionHelp {
    val framework = rememberGlassPopupAnchor()
    val scope = rememberGlassPopupAnchor()
    val root = rememberGlassPopupAnchor()
    return remember(framework, scope, root) {
        GuidePermissionHelp(mapOf(
            R.drawable.ic_material_symbol_extension to framework,
            R.drawable.ic_material_symbol_target to scope,
            R.drawable.ic_material_symbol_admin_panel_settings to root,
        ))
    }
}

@Composable
internal fun GuidePermissionHelpPopups(help: GuidePermissionHelp, backdrop: Backdrop?) {
    // As in MIUIX GlassPage, every anchor keeps its transform composed through exit.
    Box(Modifier.fillMaxSize()) {
        help.anchors.forEach { (iconRes, anchor) ->
            key(iconRes) {
                val display = help.display?.takeIf { it.iconRes == iconRes }
                GlassTransformPopup(
                    show = help.show && display != null,
                    onDismissRequest = help::dismiss,
                    anchor = anchor,
                    backdrop = backdrop,
                    anchorContent = { GuideHelpIcon(description = null) },
                    horizontalAlignment = Alignment.Start,
                    contentPadding = PaddingValues(
                        horizontal = GlassPopupDefaults.ItemPaddingHorizontal,
                        vertical = GlassPopupDefaults.ItemPaddingVertical,
                    ),
                ) {
                    if (display != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.guide_purpose_label),
                                style = MiuixTheme.textStyles.subtitle,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = display.purpose,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            display.guidance?.let { guidance ->
                                Text(
                                    text = stringResource(R.string.guide_guidance_label),
                                    style = MiuixTheme.textStyles.subtitle,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = guidance,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GuidePermissionItem(display: GuidePermissionDisplay, help: GuidePermissionHelp) {
    BasicComponent(
        startAction = { SemanticLeadingIcon(iconRes = display.iconRes) },
        endActions = { GuidePermissionStatus(display.checked, display.status) },
    ) {
        GuidePermissionTitle(display, help)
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
private fun GuidePermissionTitle(display: GuidePermissionDisplay, help: GuidePermissionHelp) {
    val anchor = help.anchors.getValue(display.iconRes)
    val detailsLabel = stringResource(R.string.guide_permission_details)
    val tooltipState = rememberTooltipState()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = display.title,
            modifier = Modifier.weight(1f, fill = false),
            style = MiuixTheme.textStyles.headline1.copy(fontWeight = FontWeight.Medium),
            color = MiuixTheme.colorScheme.onBackground,
        )
        TooltipBox(text = detailsLabel, state = tooltipState, enabled = !help.show) {
            Box(
                modifier = Modifier.size(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                IconButton(
                    onClick = {
                        tooltipState.dismiss()
                        help.open(display)
                    },
                    modifier = Modifier.size(32.dp).glassPopupAnchor(anchor, cornerRadius = 16.dp),
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                    cornerRadius = 16.dp,
                ) {
                    GuideHelpIcon(detailsLabel, Modifier.glassPopupAnchorContent(anchor))
                }
            }
        }
    }
}

@Composable
private fun GuideHelpIcon(description: String?, modifier: Modifier = Modifier) {
    Icon(
        painter = rememberSymbolPainter(MiuixIcons.Symbol.Help),
        contentDescription = description,
        modifier = modifier.size(20.dp),
        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
    )
}
