// Selection card adapted from MIUIX example ThemeSettingsPage.kt, revision 73b8e854.
// Copyright 2025, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.chaners.guiyuan.ui.screens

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.ContentLayout
import com.chaners.guiyuan.settings.LayoutProfiles
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.WifiStandardMode
import com.chaners.guiyuan.ui.components.StatusPreview
import com.chaners.guiyuan.xposed.RenderModel
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ContentLayoutPicker(
    layouts: LayoutProfiles,
    enabled: Boolean,
    lowBatteryThreshold: Int,
    wifiStandardNativeWeight: Int?,
    onSelect: (ContentLayout) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val resources = remember(context) { PreviewSysUiResources(context) }
    // All candidates use one neutral scenario, not the mutable Sandbox session.
    val sample = remember { PreviewSandboxUiState() }
    val active = layouts.active
    // The render input's radio state, font selection and Wi-Fi standard mode are shared.
    val model = rememberPreviewRenderModel(
        sample, active, resources, lowBatteryThreshold,
        wifiStandardNativeWeight.takeIf { active.wifiStandardMode != WifiStandardMode.OFF },
    )
    BasicComponent(
        title = stringResource(R.string.content_layout_title),
        summary = stringResource(
            when (layouts.selected) {
                ContentLayout.NETWORK_CENTER -> R.string.content_layout_network_center_summary
                ContentLayout.MOBILE_CENTER -> R.string.content_layout_mobile_center_summary
                ContentLayout.BATTERY_CENTER -> R.string.content_layout_battery_center_summary
            },
        ),
        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_dashboard, enabled) },
        enabled = enabled,
        bottomAction = { LayoutPreviewChoices(layouts, model, enabled, onSelect) },
    )
}

@Composable
private fun LayoutPreviewChoices(
    layouts: LayoutProfiles,
    model: RenderModel,
    enabled: Boolean,
    onSelect: (ContentLayout) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val minWidth = 80.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = if (maxWidth >= minWidth * 3 + 8.dp) 3 else 1
        val previewHeight = ((maxWidth - 4.dp * (columns - 1)) / columns)
            .coerceAtMost(PreviewReferenceWidth)
        // Keep the existing visual order independent of the persistent enum.
        val order = listOf(ContentLayout.NETWORK_CENTER, ContentLayout.MOBILE_CENTER, ContentLayout.BATTERY_CENTER)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            order.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { layout ->
                        LayoutPreviewCard(
                            profile = layouts.profiles.getValue(layout),
                            model = model,
                            isSelected = layout == layouts.selected,
                            previewHeight = previewHeight,
                            onClick = if (enabled) {
                                { if (layout != layouts.selected) onSelect(layout) }
                            } else null,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LayoutPreviewCard(
    profile: VisualCfg,
    model: RenderModel,
    isSelected: Boolean,
    previewHeight: Dp,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val enabled = onClick != null
    val accent = if (enabled) colors.primary else colors.disabledOnSecondaryVariant
    Card(
        modifier = modifier.semantics(mergeDescendants = true) {
            role = Role.RadioButton
            selected = isSelected
            if (!enabled) disabled()
        },
        cornerRadius = 26.dp,
        insideMargin = PaddingValues(vertical = 6.dp),
        colors = CardDefaults.defaultColors(color = Color.Transparent),
        onClick = onClick,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth()
                .height(previewHeight)
                .squircleBorder(
                    width = 3.dp,
                    color = if (isSelected) accent else Color.Transparent,
                    cornerRadius = 26.dp,
                )
                .padding(6.dp)
                .squircleSurface(color = colors.surface, cornerRadius = 20.dp),
        ) {
            StatusPreview(
                model = model,
                visual = profile,
                modifier = Modifier.fillMaxSize(),
                // Crop only the blank vertical margin of the Sandbox reference viewport.
                referenceSize = DpSize(PreviewReferenceWidth, PreviewReferenceWidth),
            )
        }
        Text(
            text = stringResource(
                when (profile.layout) {
                    ContentLayout.NETWORK_CENTER -> R.string.content_layout_network_center
                    ContentLayout.MOBILE_CENTER -> R.string.content_layout_mobile_center
                    ContentLayout.BATTERY_CENTER -> R.string.content_layout_battery_center
                },
            ),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            color = if (isSelected || !enabled) accent else colors.onSurfaceSecondary,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
    }
}
