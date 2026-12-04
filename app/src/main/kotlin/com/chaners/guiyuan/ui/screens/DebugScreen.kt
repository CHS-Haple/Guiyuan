package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import top.yukonga.miuix.kmp.preference.ArrowPreference

@Composable
internal fun DebugScreen(
    onBack: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenPerformance: () -> Unit,
    onOpenOnboarding: () -> Unit,
) {
    SettingsPage(
        title = stringResource(R.string.debug_title),
        onBack = onBack,
    ) {
        Section(titleRes = R.string.section_debug_diagnostics_testing, key = "debug-tools") {
            ArrowPreference(
                title = stringResource(R.string.diagnostics_title),
                startAction = {
                    SemanticLeadingIcon(
                        iconRes = R.drawable.ic_material_symbol_troubleshoot_outlined,
                    )
                },
                summary = stringResource(R.string.diagnostics_summary),
                onClick = onOpenDiagnostics,
            )
            ArrowPreference(
                title = stringResource(R.string.performance_test_title),
                startAction = {
                    SemanticLeadingIcon(
                        iconRes = R.drawable.ic_material_symbol_speed,
                    )
                },
                summary = stringResource(R.string.performance_test_summary),
                onClick = onOpenPerformance,
            )
        }
        Section(titleRes = R.string.section_debug_access, key = "debug-onboarding") {
            ArrowPreference(
                title = stringResource(R.string.debug_onboarding_title),
                startAction = {
                    SemanticLeadingIcon(
                        iconRes = R.drawable.ic_material_symbol_view_carousel,
                    )
                },
                summary = stringResource(R.string.debug_onboarding_summary),
                onClick = onOpenOnboarding,
            )
        }
    }
}
