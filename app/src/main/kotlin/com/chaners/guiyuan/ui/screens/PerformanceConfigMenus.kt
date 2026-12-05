package com.chaners.guiyuan.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.PerformanceMode
import com.chaners.guiyuan.system.PerformancePlan
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.DropdownArrowEndAction
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDropdownPopup
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchorRow
import top.yukonga.miuix.kmp.glass.glassPopupAnchorValue
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal class PerformanceConfigMenu(
    val dropdown: GlassPopupAnchor,
    val help: GlassPopupAnchor,
) {
    var bounds by mutableStateOf(Rect.Zero)
    var showDropdown by mutableStateOf(false)
    var showHelp by mutableStateOf(false)
}

internal data class PerformanceConfigMenus(val scenario: PerformanceConfigMenu, val mode: PerformanceConfigMenu)

@Composable
private fun rememberConfigMenu(): PerformanceConfigMenu {
    val dropdown = rememberGlassPopupAnchor()
    val help = rememberGlassPopupAnchor()
    return remember(dropdown, help) { PerformanceConfigMenu(dropdown, help) }
}

@Composable
internal fun rememberPerformanceConfigMenus() = PerformanceConfigMenus(rememberConfigMenu(), rememberConfigMenu())

private data class ConfigOption(val title: String, val explanation: String)

@Composable
private fun scenarioOptions() = listOf(
    ConfigOption(stringResource(R.string.performance_app_idle), stringResource(R.string.performance_explain_app_idle)),
    ConfigOption(stringResource(R.string.performance_guide_idle_title), stringResource(R.string.performance_explain_home_idle)),
    ConfigOption(stringResource(R.string.performance_guide_interaction_title), stringResource(R.string.performance_explain_cc)),
)

@Composable
private fun modeOptions() = listOf(
    ConfigOption(stringResource(R.string.performance_mode_quick), stringResource(R.string.performance_explain_quick)),
    ConfigOption(stringResource(R.string.performance_mode_standard), stringResource(R.string.performance_explain_standard)),
)

@Composable
internal fun PerformanceConfigRows(plan: PerformancePlan, menus: PerformanceConfigMenus, enabled: Boolean) {
    ConfigRow(
        title = stringResource(R.string.performance_scenario),
        selected = scenarioOptions()[plan.scenario.ordinal].title,
        icon = R.drawable.ic_material_symbol_format_list_bulleted,
        menu = menus.scenario,
        enabled = enabled,
    )
    if (plan.scenario == PerformanceScenario.IDLE_APP) {
        ConfigRow(
            title = stringResource(R.string.performance_mode),
            selected = modeOptions()[plan.mode.ordinal].title,
            icon = R.drawable.ic_material_symbol_tune,
            menu = menus.mode,
            enabled = enabled,
        )
    }
}

/** The pinned MIUIX GlassDropdownPopup demo exposes a custom BasicComponent title without cloning the popup. */
@Composable
private fun ConfigRow(title: String, selected: String, @DrawableRes icon: Int, menu: PerformanceConfigMenu, enabled: Boolean) {
    val haptics = LocalHapticFeedback.current
    val actionColor = if (enabled) MiuixTheme.colorScheme.onSurfaceVariantActions
        else MiuixTheme.colorScheme.disabledOnSecondaryVariant
    BasicComponent(
        modifier = Modifier.glassPopupAnchorRow(menu.dropdown).onGloballyPositioned { menu.bounds = it.boundsInWindow() },
        enabled = enabled,
        role = Role.DropdownList,
        onClick = {
            if (!menu.showHelp) {
                menu.showDropdown = true
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            }
        },
        startAction = { SemanticLeadingIcon(icon, enabled = enabled) },
        endActions = {
            Row(
                modifier = Modifier.glassPopupAnchorValue(menu.dropdown),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = selected,
                    modifier = Modifier.padding(end = 8.dp).weight(1f, fill = false),
                    style = MiuixTheme.textStyles.body2,
                    color = actionColor,
                    textAlign = TextAlign.End,
                )
                DropdownArrowEndAction(actionColor = actionColor)
            }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                modifier = Modifier.weight(1f, fill = false),
                style = MiuixTheme.textStyles.headline1.copy(fontWeight = FontWeight.Medium),
                color = MiuixTheme.colorScheme.onBackground,
            )
            AnchoredHelpButton(
                menu.help,
                stringResource(R.string.guide_permission_details),
                menu.showHelp,
            ) {
                if (!menu.showDropdown) menu.showHelp = true
            }
        }
    }
}

@Composable
internal fun PerformanceConfigPopups(
    menus: PerformanceConfigMenus,
    plan: PerformancePlan,
    enabled: Boolean,
    onScenario: (PerformanceScenario) -> Unit,
    onMode: (PerformanceMode) -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        ConfigPopups(menus.scenario, scenarioOptions(), plan.scenario.ordinal, enabled) { onScenario(PerformanceScenario.entries[it]) }
        if (plan.scenario == PerformanceScenario.IDLE_APP) {
            ConfigPopups(menus.mode, modeOptions(), plan.mode.ordinal, enabled) { onMode(PerformanceMode.entries[it]) }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.ConfigPopups(
    menu: PerformanceConfigMenu,
    options: List<ConfigOption>,
    selected: Int,
    enabled: Boolean,
    onSelected: (Int) -> Unit,
) {
    val backdrop = LocalGlassBackdrop.current
    val haptics = LocalHapticFeedback.current
    GlassDropdownPopup(
        show = menu.showDropdown && enabled,
        onDismissRequest = { menu.showDropdown = false },
        anchorBounds = menu.bounds,
        backdrop = backdrop,
        anchor = menu.dropdown,
    ) {
        options.forEachIndexed { index, option ->
            GlassPopupItem(text = option.title, selected = selected == index, onClick = {
                menu.showDropdown = false
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                onSelected(index)
            })
        }
    }
    GlassTransformPopup(
        show = menu.showHelp,
        onDismissRequest = { menu.showHelp = false },
        anchor = menu.help,
        backdrop = backdrop,
        anchorContent = { AnchoredHelpIcon(description = null) },
        horizontalAlignment = Alignment.Start,
        contentPadding = PaddingValues(
            horizontal = GlassPopupDefaults.ItemPaddingHorizontal,
            vertical = GlassPopupDefaults.ItemPaddingVertical,
        ),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            options.forEach { option ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(option.title, style = MiuixTheme.textStyles.subtitle, color = MiuixTheme.colorScheme.onSurface)
                    Text(option.explanation, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            }
        }
    }
}
