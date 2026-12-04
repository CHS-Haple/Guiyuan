package com.chaners.guiyuan.ui.screens

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.DiagSnapshot
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.toImageVector

/** Existing list-rise, pixel translation and placement share one animation lifecycle. */
internal class DiagnosticsLogMotion(
    val rise: Animatable<Float, AnimationVector1D>,
    val risePx: Float,
    val placementSpec: FiniteAnimationSpec<IntOffset>,
)

@Composable
internal fun rememberDiagnosticsLogMotion(
    snapshot: DiagSnapshot?,
    cachedSnapshot: DiagSnapshot?,
): DiagnosticsLogMotion {
    val placementSpec = remember { folmeSpring<IntOffset>(damping = 1f, response = 0.3f) }
    val initialSnapshot = remember { cachedSnapshot }
    val rise = remember(snapshot) {
        Animatable(if (snapshot == null || snapshot === initialSnapshot) 1f else 0f)
    }
    LaunchedEffect(rise) {
        if (rise.value == 0f) {
            withFrameNanos { } // Paint the initial position before the spring starts.
            rise.animateTo(1f, folmeSpring(damping = 1f, response = 0.55f))
        }
    }
    val risePx = with(LocalDensity.current) { 28.dp.toPx() }
    return DiagnosticsLogMotion(rise, risePx, placementSpec)
}

internal class DiagnosticsLogPresentation(
    val snapshot: DiagSnapshot?,
    val filteredLog: DiagnosticsFilteredLog,
    val captureStatus: DiagnosticsCaptureStatus,
    val loading: Boolean,
    val expandedKey: String?,
    val motion: DiagnosticsLogMotion,
)

internal fun LazyListScope.diagnosticsLogItems(
    view: DiagnosticsLogPresentation,
    context: Context,
    onToggle: (String) -> Unit,
    onRetry: () -> Unit,
) {
    diagnosticsLogHeader(view)
    when {
        view.captureStatus.showRootGuide -> diagnosticsEmptyItems(view, onRetry)
        // A refresh never substitutes a second loading state for the real content.
        // Until the first snapshot exists, the native refresh indicator is sufficient.
        view.snapshot == null -> {
            if (!view.loading) diagnosticsEmptyItems(view, onRetry)
        }
        view.filteredLog.filteredEntries.isNotEmpty() -> diagnosticsHistoryItems(view, context, onToggle)
        else -> diagnosticsEmptyItems(view, onRetry)
    }
}

private fun LazyListScope.diagnosticsHistoryItems(
    view: DiagnosticsLogPresentation,
    context: Context,
    onToggle: (String) -> Unit,
) {
    itemsIndexed(
        items = view.filteredLog.filteredEntries,
        key = { index, entry -> logRowKey(entry, index) },
    ) { index, entry ->
        val rowKey = logRowKey(entry, index)
        LogCard(
            context = context,
            entry = entry,
            expanded = view.expandedKey == rowKey,
            onToggle = { onToggle(rowKey) },
            modifier =
                Modifier
                    .animateItem(
                        fadeInSpec = null,
                        placementSpec = view.motion.placementSpec,
                        fadeOutSpec = null,
                    )
                    .graphicsLayer {
                        val shown = logProgress(view.motion.rise.value, index)
                        translationY = view.motion.risePx * (1f - shown)
                        alpha = shown
                    },
        )
    }
    item(key = "diagnostics-history-end") {
        Text(
            text = stringResource(
                when {
                    view.captureStatus.captureTruncated && view.filteredLog.filterActive -> R.string.diagnostics_events_end_truncated_filtered
                    view.captureStatus.captureTruncated -> R.string.diagnostics_events_end_truncated
                    view.filteredLog.filterActive -> R.string.diagnostics_events_end_filtered
                    else -> R.string.diagnostics_events_end
                },
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
    }
}

private fun LazyListScope.diagnosticsEmptyItems(
    view: DiagnosticsLogPresentation,
    onRetry: () -> Unit,
) {
    when {
        view.snapshot == null -> diagnosticsGuideItem("diagnostics-unavailable", view.loading, onRetry) {
            LogEmptyGuideContent(
                title = stringResource(R.string.diagnostics_unavailable_title),
                description = stringResource(R.string.diagnostics_unavailable_hint),
                note = null,
                icon = remember { MiuixIcons.Symbol.Info.toImageVector() },
            )
        }
        view.captureStatus.showRootGuide -> diagnosticsGuideItem("diagnostics-root-unavailable", view.loading, onRetry) {
            LogEmptyGuideContent(
                title = stringResource(R.string.diagnostics_root_unavailable_title),
                description = stringResource(R.string.diagnostics_root_unavailable_message),
                note = listOfNotNull(
                    stringResource(R.string.diagnostics_root_unavailable_export),
                    view.captureStatus.integrityNotice.takeIf(String::isNotEmpty),
                ).joinToString("\n"),
                icon = remember { MiuixIcons.Symbol.Report.toImageVector(weight = SymbolWeights.Medium) },
            )
        }
        view.filteredLog.entries.isEmpty() && !view.filteredLog.filterActive -> {
            diagnosticsGuideItem("diagnostics-no-events", view.loading, onRetry) {
                LogEmptyGuideContent(
                    title = stringResource(R.string.diagnostics_events_empty),
                    description = stringResource(
                        if (view.snapshot?.log?.clearedAt != null) {
                            R.string.diagnostics_history_empty
                        } else {
                            R.string.diagnostics_no_events_hint
                        },
                    ),
                    note = null,
                    icon = remember { MiuixIcons.Symbol.Info.toImageVector() },
                )
            }
        }
        else -> {
            val key = if (view.filteredLog.entries.isEmpty()) {
                "diagnostics-state-filter-empty"
            } else {
                "diagnostics-state-empty"
            }
            item(key = key) {
                LogStateCard(text = stringResource(R.string.diagnostics_filter_empty))
            }
        }
    }
}

private fun LazyListScope.diagnosticsGuideItem(
    key: String,
    busy: Boolean,
    onRetry: () -> Unit,
    content: @Composable () -> LogEmptyGuideContent,
) {
    item(key = key) {
        LogEmptyGuide(
            content = content(),
            busy = busy,
            onRetry = onRetry,
            modifier = Modifier.fillParentMaxSize(),
        )
    }
}

private fun LazyListScope.diagnosticsLogHeader(view: DiagnosticsLogPresentation) {
    if (!view.captureStatus.showRootGuide) {
        // A changing notice must not insert a new key before the summary and shift the title.
        item(key = "diagnostics-header") {
            Column(
                modifier = Modifier.graphicsLayer {
                    val shown = logProgress(view.motion.rise.value, 0)
                    translationY = view.motion.risePx * (1f - shown)
                    alpha = shown
                },
            ) {
                if (view.filteredLog.filteredEntries.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.diagnostics_events_summary, view.filteredLog.filteredEntries.size),
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .padding(top = 6.dp, bottom = 4.dp),
                        style = MiuixTheme.textStyles.subtitle,
                        color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
                    )
                }
                AnimatedContent(
                    targetState = view.captureStatus.detailStatus to view.captureStatus.detailActive,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "diagnostics-detail-status",
                ) { (status, active) ->
                    if (status != null) {
                        Text(
                            text = status,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                            style = if (active) MiuixTheme.textStyles.footnote1 else MiuixTheme.textStyles.body2,
                            color = if (active) {
                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                            } else {
                                MiuixTheme.colorScheme.onSurfaceSecondary
                            },
                        )
                    }
                }
                if (view.captureStatus.integrityNotice.isNotEmpty()) {
                    Text(
                        text = view.captureStatus.integrityNotice,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary,
                    )
                }
            }
        }
    }
}

private fun logProgress(progress: Float, index: Int): Float {
    // Off-screen rows share the last visible row's start.
    val start = index.coerceAtMost(7) * 0.07f
    return ((progress - start) / (1f - start)).coerceIn(0f, 1f)
}
