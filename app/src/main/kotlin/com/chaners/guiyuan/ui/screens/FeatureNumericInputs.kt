package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.settings.VisualCfg

internal class FeatureNumberEditor(
    val input: IntegerEditor,
    private val targetName: MutableState<String?>,
    private val scopeKey: MutableState<String?>,
) {
    val target: FeatureNumber? get() = FeatureNumber.entries.firstOrNull { it.name == targetName.value }

    fun open(target: FeatureNumber, setting: FeatureNumberSpec, visual: VisualCfg) {
        if (input.editing || !setting.enabled) return
        targetName.value = target.name
        scopeKey.value = target.ownerKey(visual)
        input.open(setting.range.displayValue(setting.value))
    }

    fun owns(target: FeatureNumber, visual: VisualCfg): Boolean =
        this.target == target && scopeKey.value == target.ownerKey(visual)

    fun confirm(target: FeatureNumber, settings: FeatureSettingsData, entered: Int) {
        val current = settings.copy(feature = settings.featureRepo.current(), visual = settings.visualRepo.current())
        val spec = target.bind(current)
        val range = spec.range
        if (owns(target, current.visual) && spec.enabled &&
            entered in range.displayRange && entered != range.displayValue(spec.value)
        ) {
            spec.write(range.unit.raw(entered).coerceIn(range.valueRange))
        }
    }
}

@Composable
internal fun rememberFeatureNumberEditor(): FeatureNumberEditor {
    val input = rememberIntegerEditor()
    val target = rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberSaveable { mutableStateOf<String?>(null) }
    return remember(input, target, scope) { FeatureNumberEditor(input, target, scope) }
}

internal data class FeatureNumericPage(val settings: FeatureSettingsData, val editor: FeatureNumberEditor)

internal val LocalFeatureNumericPage = compositionLocalOf<FeatureNumericPage> {
    error("Feature numeric preferences must be hosted by FeaturesScreen")
}

@Composable
internal fun FeatureNumericSlider(
    target: FeatureNumber,
    startAction: @Composable (() -> Unit)?,
    summary: String? = null,
) {
    val (settings, editor) = LocalFeatureNumericPage.current
    val spec = target.bind(settings)
    NumericSliderPreference(
        value = spec.value,
        onValueChange = spec.write,
        presentation = NumericSliderPresentation(stringResource(target.titleRes), startAction, summary),
        range = spec.range,
        enabled = spec.enabled,
        holdDownState = editor.input.editing && editor.target == target,
        onOpenDialog = { editor.open(target, spec, settings.visual) },
    )
}

@Composable
internal fun FeatureNumericDialog(page: FeatureNumericPage) {
    val (settings, editor) = page
    val target = editor.target ?: return
    val spec = target.bind(settings)
    val available = spec.enabled && editor.owns(target, settings.visual)
    LaunchedEffect(available, editor.input.editing) {
        if (!available) editor.input.dismiss()
    }
    IntegerInputDialog(
        editor = editor.input,
        confirmEnabled = available,
        model = spec.range.inputModel(stringResource(target.titleRes)),
        onConfirm = { entered -> editor.confirm(target, settings, entered) },
    )
}
