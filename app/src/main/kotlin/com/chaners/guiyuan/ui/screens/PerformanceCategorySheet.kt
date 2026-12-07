package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import com.chaners.guiyuan.ui.components.UiOverlayBottomSheet
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class PerformanceCategoryData(
    val category: RoundCategory,
    val round: PerformanceRound,
    val showModuleBuild: Boolean,
    val visible: Boolean,
)

/** Native secondary sheet: parent scroll and pager stay mounted until dismissal completes. */
@Composable
internal fun PerformanceCategorySheet(
    selected: PerformanceCategoryData?,
    data: PerformanceDetailsData,
    detailBackdrop: LayerBackdrop?,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    // Visibility changes must not reset the outgoing sheet's scroll during its exit animation.
    val scroll = key(selected?.category, selected?.round) { rememberScrollState() }
    UiOverlayBottomSheet(
        show = selected?.visible == true,
        modifier = Modifier.fillMaxHeight(0.85f)
            .then(if (detailBackdrop != null) Modifier.layerBackdrop(detailBackdrop) else Modifier),
        title = selected?.let { stringResource(it.category.titleRes) },
        backgroundColor = MiuixTheme.colorScheme.surface,
        enableWindowDim = false,
        progressiveBlur = true,
        scrollOffset = { scroll.value.toFloat() },
        startAction = { progressive -> PerformanceDetailClose(progressive, onDismiss, back = true) },
        endAction = { progressive ->
            PerformanceDetailMore(progressive, data.report, detailBackdrop, scroll.value > 0, data.deletion)
        },
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
    ) { padding ->
        if (selected != null) {
            CompositionLocalProvider(LocalGlassBackdrop provides detailBackdrop) {
                DetailPage(scroll, padding) {
                    RoundCategoryContent(
                        selected.category, selected.round, data.state.scenario,
                        selected.showModuleBuild, data.reportContext?.appIdentity?.build,
                    )
                }
            }
        }
    }
}
