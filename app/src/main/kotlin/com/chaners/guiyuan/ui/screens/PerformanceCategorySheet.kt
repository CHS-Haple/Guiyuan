package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.PerformanceScenario
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import com.chaners.guiyuan.ui.components.UiOverlayBottomSheet
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Native secondary sheet: parent scroll and pager stay mounted until dismissal completes. */
@Composable
internal fun PerformanceCategorySheet(
    show: Boolean,
    category: RoundCategory?,
    round: PerformanceRound?,
    scenario: PerformanceScenario,
    showModuleBuild: Boolean,
    installedBuild: String?,
    detailBackdrop: LayerBackdrop?,
    report: PerformanceReportActions,
    deletion: ReportMenuDeletion?,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val scroll = key(category, round) { rememberScrollState() }
    UiOverlayBottomSheet(
        show = show && category != null && round != null,
        modifier = Modifier.fillMaxHeight(0.85f)
            .then(if (detailBackdrop != null) Modifier.layerBackdrop(detailBackdrop) else Modifier),
        title = category?.let { stringResource(it.titleRes) },
        backgroundColor = MiuixTheme.colorScheme.surface,
        enableWindowDim = false,
        progressiveBlur = true,
        scrollOffset = { scroll.value.toFloat() },
        startAction = { progressive -> PerformanceDetailClose(progressive, onDismiss, back = true) },
        endAction = { progressive ->
            PerformanceDetailMore(progressive, report, detailBackdrop, scroll.value > 0, deletion)
        },
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) { padding ->
        if (category != null && round != null) {
            CompositionLocalProvider(LocalGlassBackdrop provides detailBackdrop) {
                DetailPage(scroll, padding) {
                    RoundCategoryContent(category, round, scenario, showModuleBuild, installedBuild)
                }
            }
        }
    }
}
