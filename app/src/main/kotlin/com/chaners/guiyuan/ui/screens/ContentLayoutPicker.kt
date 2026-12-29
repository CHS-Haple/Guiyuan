package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.ContentLayout
import com.chaners.guiyuan.settings.VisualCfg
import top.yukonga.miuix.kmp.basic.BasicComponent

internal fun layoutChoiceVisual(layout: ContentLayout): VisualCfg =
    VisualCfg(layout = layout, showTopReadout = true)

@Composable
internal fun ContentLayoutPicker(
    selected: ContentLayout,
    enabled: Boolean,
    onSelect: (ContentLayout) -> Unit,
) {
    BasicComponent(
        title = stringResource(R.string.content_layout_title),
        summary = stringResource(R.string.content_layout_summary),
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
                    visual = layoutChoiceVisual(layout),
                    selected = layout == selected,
                    onClick = if (enabled) {
                        { if (layout != selected) onSelect(layout) }
                    } else null,
                )
            }, SingleChoiceModel)
        },
    )
}
