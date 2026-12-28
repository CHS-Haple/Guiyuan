package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.NativeFontAxis
import com.chaners.guiyuan.settings.WifiStandardMode
import com.chaners.guiyuan.ui.components.StatusPreview
import com.chaners.guiyuan.xposed.RenderModel
import com.chaners.guiyuan.ui.components.PreviewSummary
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

// Preview callers must invalidate native resources on configuration changes.
@Composable
internal fun rememberPreviewRenderModel(
    state: PreviewSandboxUiState,
    visual: VisualCfg,
    resources: PreviewSysUiResources,
    lowBatteryThreshold: Int,
): RenderModel {
    val selection = visual.typography
    val context = LocalContext.current.applicationContext
    val nativeWeight = if (visual.wifiStandardMode != WifiStandardMode.OFF &&
        state.previewCenterSource() == PreviewCenterSource.WIFI
    ) {
        key(context, selection) {
            remember(context, selection) { NativeFontAxis.observe(context, selection) }
                .collectAsState(initial = NativeFontAxis.Reports()).value.wifiStandard.nativeWeight
        }
    } else null
    return rememberPreviewRenderModel(state, visual, resources, lowBatteryThreshold, nativeWeight)
}

@Composable
internal fun rememberPreviewRenderModel(
    state: PreviewSandboxUiState,
    visual: VisualCfg,
    resources: PreviewSysUiResources,
    lowBatteryThreshold: Int,
    nativeWeight: Int?,
): RenderModel {
    val configuration = LocalConfiguration.current
    val selection = visual.typography
    return remember(state, visual.dualSignal, selection, resources, lowBatteryThreshold, configuration, nativeWeight) {
        state.toRenderModel(
            resources,
            PreviewRenderOptions(
                dualSignalEnabled = visual.dualSignal,
                lowBatteryThreshold = lowBatteryThreshold,
                fontSelection = selection,
                wifiStandardNativeWeight = nativeWeight,
            ),
        )
    }
}

@Composable
internal fun SandboxFullPreview(
    state: PreviewSandboxUiState,
    model: RenderModel,
    visual: VisualCfg,
    showDescription: Boolean = true,
) {
    if (showDescription) {
        Text(
            text = stringResource(R.string.home_preview_sandbox_summary),
            modifier = Modifier.padding(top = 2.dp),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (showDescription) 8.dp else 0.dp)
            .height(192.dp),
        contentAlignment = Alignment.Center,
    ) {
        StatusPreview(
            model = model,
            visual = visual,
            modifier = Modifier
                .width(PreviewReferenceWidth)
                .height(SandboxPreviewHeight),
        )
    }
    PreviewSummary(state, modifier = Modifier.padding(top = 4.dp))
}

// Draw into the actual compact View rather than resampling a full-sized GPU layer.
@Composable
internal fun SandboxDockIcon(
    model: RenderModel,
    visual: VisualCfg,
) {
    val compactHeight = TopAppBarDefaults.SmallTopAppBarCenterHeight
    val compactWidth = compactHeight * (PreviewReferenceWidth.value / SandboxPreviewHeight.value)
    StatusPreview(
        model = model,
        visual = visual,
        modifier = Modifier.size(compactWidth, compactHeight),
        referenceSize = DpSize(PreviewReferenceWidth, SandboxPreviewHeight),
    )
}

internal val PreviewReferenceWidth = 120.dp
private val SandboxPreviewHeight = 184.dp
