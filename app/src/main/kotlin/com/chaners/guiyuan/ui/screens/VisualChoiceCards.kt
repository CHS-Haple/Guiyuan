// Selection card adapted from MIUIX example ThemeSettingsPage.kt, revision 73b8e854.
// Copyright 2025, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.chaners.guiyuan.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.ui.components.StatusPreview
import com.chaners.guiyuan.xposed.DualMobileLevels
import com.chaners.guiyuan.xposed.RenderModel
import com.chaners.guiyuan.xposed.network.CenterIndicator
import com.chaners.guiyuan.xposed.network.InternetState
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

// Fixed mobile-data illustrations, not device state or saved visual preferences.
internal val SingleChoiceModel = RenderModel(
    batteryPercent = 87,
    charging = false,
    centerIndicator = CenterIndicator.MobileType(
        label = "5G",
        enhanced = false,
        internet = InternetState.VALIDATED,
    ),
    mobileLevel = 3,
    effectiveDataSubscriptionId = -1,
)

internal val DualChoiceModel = SingleChoiceModel.copy(dualMobileLevels = DualMobileLevels(3, 2))

internal data class VisualChoice(
    @StringRes val title: Int,
    val visual: VisualCfg,
    val selected: Boolean,
    val onClick: (() -> Unit)?,
)

@Composable
internal fun VisualChoiceCards(
    choices: List<VisualChoice>,
    model: RenderModel,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val minWidth = 80.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val count = choices.size
        val spacing = 4.dp
        val columns = if (maxWidth >= minWidth * count + spacing * (count - 1)) count else 1
        val previewHeight = ((maxWidth - spacing * (columns - 1)) / columns)
            .coerceAtMost(PreviewReferenceSize.width)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            choices.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    row.forEach { choice ->
                        VisualChoiceCard(choice, model, previewHeight, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun VisualChoiceCard(
    choice: VisualChoice,
    model: RenderModel,
    previewHeight: Dp,
    modifier: Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val enabled = choice.onClick != null
    val accent = if (enabled) colors.primary else colors.disabledOnSecondaryVariant
    Card(
        modifier = modifier.semantics(mergeDescendants = true) {
            role = Role.RadioButton
            selected = choice.selected
            if (!enabled) disabled()
        },
        cornerRadius = 26.dp,
        insideMargin = PaddingValues(vertical = 6.dp),
        colors = CardDefaults.defaultColors(color = Color.Transparent),
        onClick = choice.onClick,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth()
                .height(previewHeight)
                .squircleBorder(
                    width = 3.dp,
                    color = if (choice.selected) accent else Color.Transparent,
                    cornerRadius = 26.dp,
                )
                .padding(6.dp)
                .squircleSurface(color = colors.surface, cornerRadius = 20.dp),
        ) {
            StatusPreview(
                model = model,
                visual = choice.visual,
                modifier = Modifier.fillMaxSize(),
                // Keep the Sandbox headroom for readouts outside the logical square.
                referenceSize = PreviewReferenceSize,
            )
        }
        Text(
            text = stringResource(choice.title),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            color = if (choice.selected || !enabled) accent else colors.onSurfaceSecondary,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
    }
}
