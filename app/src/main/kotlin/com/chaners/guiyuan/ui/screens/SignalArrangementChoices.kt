package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.SignalDotArrangement
import com.chaners.guiyuan.settings.VisualCfg
import top.yukonga.miuix.kmp.basic.BasicComponent

// NETWORK_CENTER keeps the outer dot arrangements visible in the mobile-data sample.
internal fun signalChoiceVisual(dualRow: Boolean, arrangement: SignalDotArrangement): VisualCfg =
    if (dualRow) VisualCfg(dualSignal = true, dualRowDotArrangement = arrangement)
    else VisualCfg(singleRowDotArrangement = arrangement)

@Composable
internal fun SingleSignalArrangementChoice(settings: FeaturesSectionSettings) {
    if (settings.search.matches(R.string.single_row_signal_dot_arrangement_title)) {
        SignalArrangementPicker(settings, dualRow = false)
    }
}

// A filtered child hidden by the current arrangement needs its existing parent choice.
internal fun PageSearch.matchesDualArrangement(
    arrangement: SignalDotArrangement,
    bothSidesSearch: Boolean,
): Boolean = matches(R.string.dual_row_signal_dot_arrangement_title) ||
    if (arrangement == SignalDotArrangement.BOTH_SIDES) {
        filtering && any(R.string.mobile_signal_dot_vertical_offset, R.string.battery_lower_opening_title)
    } else bothSidesSearch

@Composable
internal fun DualSignalArrangementChoice(
    settings: FeaturesSectionSettings,
    bothSidesSearch: Boolean,
) {
    val search = settings.search
    val visual = settings.visual
    AnimatedPreferenceGroup(visible = visual.dualSignal) {
        if (search.matchesDualArrangement(visual.dualRowDotArrangement, bothSidesSearch)) {
            SignalArrangementPicker(settings, dualRow = true)
        }
    }
}

@Composable
private fun SignalArrangementPicker(
    settings: FeaturesSectionSettings,
    dualRow: Boolean,
) {
    val visual = settings.visual
    val enabled = settings.feature.enabled && (!dualRow || visual.dualSignal)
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
                    visual = signalChoiceVisual(dualRow, arrangement),
                    selected = arrangement == selected,
                    onClick = if (enabled) {
                        { if (arrangement != selected) onSelect(arrangement) }
                    } else null,
                )
            }, if (dualRow) DualChoiceModel else SingleChoiceModel)
        },
    )
}
