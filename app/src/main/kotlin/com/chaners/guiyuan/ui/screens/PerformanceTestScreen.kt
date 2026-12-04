package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import top.yukonga.miuix.kmp.basic.BasicComponent

@Composable
internal fun PerformanceTestScreen(onBack: () -> Unit) {
    SettingsPage(
        title = stringResource(R.string.performance_test_title),
        onBack = onBack,
    ) {
        Section(key = "performance-test-unavailable") {
            BasicComponent(
                title = stringResource(R.string.performance_test_unavailable_title),
                startAction = {
                    SemanticLeadingIcon(iconRes = R.drawable.ic_material_symbol_info)
                },
                summary = stringResource(R.string.performance_test_unavailable_summary),
            )
        }
    }
}
