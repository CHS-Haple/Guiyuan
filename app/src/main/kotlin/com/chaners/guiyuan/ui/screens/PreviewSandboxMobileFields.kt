package com.chaners.guiyuan.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.ui.components.signalValueText
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.SliderDefaults

@Composable
internal fun SandboxMobileDropdown(
    @StringRes titleRes: Int,
    choices: List<Pair<PreviewMobileNetwork, String>>,
    options: List<String>,
    network: PreviewMobileNetwork,
    onChange: (PreviewMobileNetwork) -> Unit,
) {
    UiDropdownPreference(
        title = stringResource(titleRes),
        startAction = {
            SemanticLeadingIcon(
                iconRes = R.drawable.ic_material_symbol_signal_cellular_alt,
                detailRes = R.drawable.ic_material_symbol_category_w500,
            )
        },
        items = options,
        selectedIndex = choices.indexOfFirst { it.first == network }.coerceAtLeast(0),
        onSelectedIndexChange = { index ->
            choices.getOrNull(index)?.first?.let(onChange)
        },
        insideMargin = SandboxPrefInsideMargin,
        maxHeight = 360.dp,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
internal fun SandboxMobileSignalSlider(
    @StringRes titleRes: Int,
    level: Int,
    enabled: Boolean,
    summary: String?,
    onChange: (Int) -> Unit,
) {
    ThumbSliderPreference(
        value = level.toFloat(),
        onValueChange = { value ->
            if (enabled) onChange(value.roundToInt().coerceIn(0, 4))
        },
        presentation = NumericSliderPresentation(
            title = stringResource(titleRes),
            summary = summary,
            startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_signal_cellular_alt) },
            insideMargin = SandboxPrefInsideMargin,
            enabled = enabled,
            valueText = signalValueText(level),
        ),
        range = NumericSliderRange(
            valueRange = 0f..4f,
            unit = NumericSliderUnit.INTEGER,
            steps = 3,
            hapticEffect = SliderDefaults.SliderHapticEffect.Step,
            keyPoints = listOf(0f, 1f, 2f, 3f, 4f),
        ),
    )
}
