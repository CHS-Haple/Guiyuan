package com.chaners.guiyuan.ui.screens

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.NETWORK_TOP_OFFSET_MAX
import com.chaners.guiyuan.settings.NETWORK_TOP_OFFSET_MIN
import top.yukonga.miuix.kmp.basic.SliderDefaults

@Composable
internal fun IndicatorVerticalOffsetSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    @StringRes titleRes: Int,
    @DrawableRes iconRes: Int,
    enabled: Boolean,
) {
    NumericSliderPreference(
        value = value,
        onValueChange = onValueChange,
        presentation = NumericSliderPresentation(
            title = stringResource(titleRes),
            startAction = {
                SemanticLeadingIcon(iconRes, enabled, R.drawable.ic_material_symbol_height_w500)
            },
        ),
        enabled = enabled,
        range = NumericSliderRange(
            valueRange = NETWORK_TOP_OFFSET_MIN..NETWORK_TOP_OFFSET_MAX,
            unit = NumericSliderUnit.INTEGER,
            steps = 19,
            keyPoints = listOf(0f),
            magnetThreshold = 0.035f,
            hapticEffect = SliderDefaults.SliderHapticEffect.Step,
        ),
    )
}
