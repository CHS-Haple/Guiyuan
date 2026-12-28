package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.ContentLayout
import com.chaners.guiyuan.settings.LayoutProfiles
import com.chaners.guiyuan.settings.WifiStandardMode
import top.yukonga.miuix.kmp.basic.BasicComponent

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
        bottomAction = {
            // Keep the presented order independent of the persisted enum.
            val choices = listOf(
                ContentLayout.NETWORK_CENTER to R.string.content_layout_network_center,
                ContentLayout.MOBILE_CENTER to R.string.content_layout_mobile_center,
                ContentLayout.BATTERY_CENTER to R.string.content_layout_battery_center,
            )
            VisualChoiceCards(choices.map { (layout, label) ->
                VisualChoice(
                    title = label,
                    visual = layouts.profiles.getValue(layout),
                    selected = layout == layouts.selected,
                    onClick = if (enabled) {
                        { if (layout != layouts.selected) onSelect(layout) }
                    } else null,
                )
            }, model)
        },
    )
}
