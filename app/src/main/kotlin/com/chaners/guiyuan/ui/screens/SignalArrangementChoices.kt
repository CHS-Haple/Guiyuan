package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.SignalDotArrangement
import com.chaners.guiyuan.settings.WifiStandardMode
import top.yukonga.miuix.kmp.basic.BasicComponent

@Composable
internal fun SignalArrangementChoices(
    settings: FeaturesSectionSettings,
    wifiStandardNativeWeight: Int?,
    bothSidesSearch: Boolean,
) {
    val search = settings.search
    val visual = settings.visual
    val context = LocalContext.current.applicationContext
    val resources = remember(context) { PreviewSysUiResources(context) }
    if (search.matches(R.string.single_row_signal_dot_arrangement_title)) {
        SignalArrangementPicker(settings, resources, wifiStandardNativeWeight, dualRow = false)
    }
    AnimatedPreferenceGroup(visible = visual.dualSignal) {
        if (search.matches(R.string.dual_row_signal_dot_arrangement_title) ||
            (bothSidesSearch && visual.dualRowDotArrangement != SignalDotArrangement.BOTH_SIDES)) {
            SignalArrangementPicker(settings, resources, wifiStandardNativeWeight, dualRow = true)
        }
    }
}

@Composable
private fun SignalArrangementPicker(
    settings: FeaturesSectionSettings,
    resources: PreviewSysUiResources,
    wifiStandardNativeWeight: Int?,
    dualRow: Boolean,
) {
    val visual = settings.visual
    val enabled = settings.feature.enabled && (!dualRow || visual.dualSignal)
    // Wi-Fi keeps dots outside the center in every content layout.
    // SIM count chooses the actual renderer row count, independently of the preference.
    val sample = remember(dualRow) {
        PreviewSandboxUiState(
            networkMode = PreviewNetworkMode.WIFI,
            simCards = if (dualRow) PreviewSimCards.BOTH else PreviewSimCards.SIM1_ONLY,
        )
    }
    // Retain the depicted dual-row scenario until the existing exit animation finishes.
    val previewVisual = if (dualRow) visual.copy(dualSignal = true) else visual
    val model = rememberPreviewRenderModel(
        sample, previewVisual, resources, settings.feature.lowBatteryThreshold,
        wifiStandardNativeWeight.takeIf { visual.wifiStandardMode != WifiStandardMode.OFF },
    )
    val selected = if (dualRow) visual.dualRowDotArrangement else visual.singleRowDotArrangement
    val arrangements = if (dualRow) SignalDotArrangement.entries else
        listOf(SignalDotArrangement.CURVED, SignalDotArrangement.HORIZONTAL)
    val onSelect = if (dualRow) settings.visualRepo::setDualRowDotArrangement else
        settings.visualRepo::setSingleRowDotArrangement
    BasicComponent(
        title = stringResource(if (dualRow) R.string.dual_row_signal_dot_arrangement_title
            else R.string.single_row_signal_dot_arrangement_title),
        summary = stringResource(R.string.outer_signal_dots_only_summary),
        startAction = {
            SemanticLeadingIcon(
                if (dualRow) R.drawable.ic_material_symbol_sim_cards else R.drawable.ic_material_symbol_sim_card,
                enabled,
                R.drawable.ic_material_symbol_layers,
            )
        },
        enabled = enabled,
        bottomAction = {
            VisualChoiceCards(arrangements.map { arrangement ->
                VisualChoice(
                    title = when (arrangement) {
                        SignalDotArrangement.CURVED -> R.string.signal_dot_arrangement_curved
                        SignalDotArrangement.HORIZONTAL -> R.string.signal_dot_arrangement_horizontal
                        SignalDotArrangement.BOTH_SIDES -> R.string.signal_dot_arrangement_both_sides
                    },
                    visual = if (dualRow) previewVisual.copy(dualRowDotArrangement = arrangement)
                        else previewVisual.copy(singleRowDotArrangement = arrangement),
                    selected = arrangement == selected,
                    onClick = if (enabled) {
                        { if (arrangement != selected) onSelect(arrangement) }
                    } else null,
                )
            }, model)
        },
    )
}
