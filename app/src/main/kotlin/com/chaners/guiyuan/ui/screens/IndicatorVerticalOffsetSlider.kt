package com.chaners.guiyuan.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import com.chaners.guiyuan.R

@Composable
internal fun IndicatorVerticalOffsetSlider(
    target: FeatureNumber,
    @DrawableRes iconRes: Int,
    enabled: Boolean,
) {
    FeatureNumericSlider(
        target = target,
        startAction = {
            SemanticLeadingIcon(iconRes, enabled, R.drawable.ic_material_symbol_height_w500)
        },
    )
}
