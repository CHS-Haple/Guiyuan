package com.chaners.guiyuan.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.FontFamilyChoice
import com.chaners.guiyuan.settings.FontWeightMode
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.VisualRepo
import com.chaners.guiyuan.settings.resolvedDisplayFamily

internal fun LazyListScope.featureTypographySection(
    search: PageSearch,
    visual: VisualCfg,
    repo: VisualRepo,
    enabled: Boolean,
) {
    GroupedPreferenceSection(R.string.section_typography, "features-typography", buildList {
        if (search.matches(R.string.font_family_title)) add(PreferenceCardItem("font-family") {
            FontFamilyPreference(visual.typography.family, repo, enabled)
        })
        if (search.matches(R.string.font_weight_mode_title)) add(PreferenceCardItem("font-weight-mode") {
            UiDropdownPreference(
                items = FontWeightMode.entries.map { stringResource(fontWeightMethodLabel(it)) },
                selectedIndex = visual.typography.mode.ordinal,
                title = stringResource(R.string.font_weight_mode_title),
                summary = stringResource(R.string.font_weight_mode_summary),
                startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_line_weight, enabled) },
                enabled = enabled,
                onSelectedIndexChange = { FontWeightMode.entries.getOrNull(it)?.let(repo::setFontWeightMode) },
            )
        })
    })
}

@Composable
private fun FontFamilyPreference(selected: FontFamilyChoice, repo: VisualRepo, enabled: Boolean) {
    val configuration = LocalConfiguration.current
    val available = remember(configuration) {
        FontFamilyChoice.entries.mapNotNull { choice ->
            if (choice == FontFamilyChoice.SYSTEM) choice to null
            else choice.resolve()?.let { choice to it.resolvedDisplayFamily() }
        }.toMap()
    }
    val choices = remember(available, selected) {
        if (selected in available) available.keys.toList() else available.keys.toList() + selected
    }
    UiDropdownPreference(
        items = choices.map {
            val label = stringResource(fontFamilyLabel(it))
            val familyName = available[it]
            when {
                it !in available -> stringResource(R.string.font_family_missing_option, label)
                familyName == null || familyName.equals(label, ignoreCase = true) -> label
                else -> stringResource(R.string.font_family_named_option, label, familyName)
            }
        },
        selectedIndex = choices.indexOf(selected),
        title = stringResource(R.string.font_family_title),
        summary = stringResource(R.string.font_family_summary),
        startAction = { SemanticLeadingIcon(R.drawable.ic_material_symbol_text_fields, enabled) },
        enabled = enabled,
        onSelectedIndexChange = { index -> choices.getOrNull(index)?.takeIf { it in available }?.let(repo::setFontFamily) },
    )
}

@StringRes
internal fun fontWeightMethodLabel(mode: FontWeightMode): Int = when (mode) {
    FontWeightMode.AUTO -> R.string.font_weight_method_auto
    FontWeightMode.OVERRIDE -> R.string.font_weight_method_override
    FontWeightMode.VARIATION_SETTINGS -> R.string.font_weight_method_settings
    FontWeightMode.TYPEFACE -> R.string.font_weight_method_typeface
}

@StringRes
internal fun fontFamilyLabel(family: FontFamilyChoice): Int = when (family) {
    FontFamilyChoice.SYSTEM -> R.string.font_family_system
    FontFamilyChoice.SANS -> R.string.font_family_sans
    FontFamilyChoice.CONDENSED -> R.string.font_family_condensed
    FontFamilyChoice.SERIF -> R.string.font_family_serif
    FontFamilyChoice.MONOSPACE -> R.string.font_family_monospace
    FontFamilyChoice.MI_PRO -> R.string.font_family_mi_pro
    FontFamilyChoice.MI_SANS -> R.string.font_family_mi_sans
}
