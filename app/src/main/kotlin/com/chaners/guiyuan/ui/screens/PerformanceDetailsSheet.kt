package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.system.ModuleActivityOutcome
import com.chaners.guiyuan.system.PerformanceMode
import com.chaners.guiyuan.system.PerformanceReportContext
import com.chaners.guiyuan.system.PerformanceRound
import com.chaners.guiyuan.system.PerformanceState
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import com.chaners.guiyuan.ui.components.UiOverlayBottomSheet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal data class PerformanceDetailsData(
    val state: PerformanceState,
    val reportContext: PerformanceReportContext?,
    val report: PerformanceReportActions,
    val deletion: ReportMenuDeletion?,
)

/** One overview and one page per recorded round, following the upstream sheet/pager pattern. */
@Composable
internal fun PerformanceDetailsSheet(
    show: Boolean,
    data: PerformanceDetailsData,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val state = data.state
    val pages = rememberDetailsPager(state)
    var selection by remember(state) { mutableStateOf<DetailSelection?>(null) }
    var showCategory by remember(state) { mutableStateOf(false) }
    val sheetColor = MiuixTheme.colorScheme.surface
    val sheetBackdrop = if (isRuntimeShaderSupported()) {
        rememberLayerBackdrop(onDrawUnderlay = { drawRect(sheetColor) })
    } else null
    val detailBackdrop = if (sheetBackdrop != null) {
        rememberLayerBackdrop(onDrawUnderlay = { drawRect(sheetColor) })
    } else null
    val openCategory: (DetailSelection) -> Unit = { request ->
        if (selection == null) {
            selection = request
            showCategory = true
        }
    }
    LaunchedEffect(show, state) {
        if (show) {
            selection = null
            showCategory = false
            pages.reset()
        } else {
            showCategory = false
        }
    }
    DetailsPagerOverlay(
        data = data,
        pages = pages,
        display = DetailsPagerDisplay(show, selection == null, sheetBackdrop),
        actions = DetailsPagerActions(onDismiss, onDismissFinished, openCategory),
    )

    // Both sibling sheets sample the original page, not an already tinted sheet.
    // Each sheet still records its own local backdrop for its report menu.
    val selected = selection
    PerformanceCategorySheet(
        selected = selected?.let { request ->
            pages.rounds.getOrNull(request.roundIndex)?.let { round ->
                PerformanceCategoryData(request.category, round, pages.sharedModuleBuild == null, show && showCategory)
            }
        },
        data = data,
        detailBackdrop = detailBackdrop,
        onDismiss = { showCategory = false },
        onDismissFinished = {
            if (!showCategory && selection == selected) selection = null
        },
    )
}

/** Existing per-view pager state; no new effect or state writer. */
private class DetailsPager(
    val rounds: List<PerformanceRound>,
    val sharedModuleBuild: String?,
    val titles: List<String>,
    val pager: PagerState,
    val scrolls: List<ScrollState>,
    private val scope: CoroutineScope,
) {
    val selectedPage: Int get() = pager.targetPage.coerceIn(titles.indices)
    val scrollOffset: Int get() = scrolls[pager.currentPage.coerceIn(scrolls.indices)].value

    fun select(index: Int) {
        scope.launch { pager.animateScrollToPage(index) }
    }

    suspend fun reset() {
        pager.scrollToPage(0)
        scrolls.forEach { it.scrollTo(0) }
    }
}

@Composable
private fun rememberDetailsPager(state: PerformanceState): DetailsPager {
    val rounds = state.recordedRounds()
    val sharedModuleBuild = commonRuntimeBuild(rounds)
    val titles = listOf(stringResource(R.string.performance_details_overview)) + rounds.mapIndexed { index, _ ->
        if (state.plan.mode == PerformanceMode.QUICK) stringResource(R.string.performance_details_data)
        else stringResource(R.string.performance_round_number, index + 1)
    }
    val pager = rememberPagerState { titles.size }
    val scrolls = titles.indices.map { index -> key(index) { rememberScrollState() } }
    return DetailsPager(rounds, sharedModuleBuild, titles, pager, scrolls, rememberCoroutineScope())
}

private data class DetailsPagerDisplay(val show: Boolean, val allowDismiss: Boolean, val backdrop: LayerBackdrop?)
private data class DetailsPagerActions(
    val onDismiss: () -> Unit,
    val onDismissFinished: () -> Unit,
    val onOpenCategory: (DetailSelection) -> Unit,
)

@Composable
private fun DetailsPagerOverlay(
    data: PerformanceDetailsData,
    pages: DetailsPager,
    display: DetailsPagerDisplay,
    actions: DetailsPagerActions,
) {
    val (state, reportContext, report, deletion) = data
    UiOverlayBottomSheet(
        show = display.show,
        modifier = Modifier.fillMaxHeight(0.85f)
            .then(if (display.backdrop != null) Modifier.layerBackdrop(display.backdrop) else Modifier),
        title = stringResource(R.string.performance_details),
        backgroundColor = MiuixTheme.colorScheme.surface,
        scrollOffset = {
            pages.scrollOffset.toFloat()
        },
        // Keep the parent mounted and protected until the native child sheet finishes hiding.
        allowDismiss = display.allowDismiss,
        onDismissRequest = actions.onDismiss,
        onDismissFinished = actions.onDismissFinished,
        startAction = { progressive -> PerformanceDetailClose(progressive, actions.onDismiss) },
        endAction = { progressive ->
            PerformanceDetailMore(
                progressive, report, display.backdrop,
                pages.scrollOffset > 0,
                deletion,
            )
        },
        headerBottomContent = {
            if (pages.titles.size > 1) {
                DetailTabs(pages.titles, pages.selectedPage, pages.scrollOffset > 0, pages::select)
            }
        },
    ) { padding ->
        HorizontalPager(state = pages.pager, modifier = Modifier.fillMaxWidth()) { page ->
            DetailPage(pages.scrolls[page], padding) {
                if (page == 0) DetailOverview(state, reportContext, pages.sharedModuleBuild) { category ->
                    actions.onOpenCategory(DetailSelection(0, category))
                }
                else DetailRoundMenu(pages.rounds[page - 1], state.plan.requestsTrace) { category ->
                    actions.onOpenCategory(DetailSelection(page - 1, category))
                }
            }
        }
    }
}

@Composable
private fun DetailTabs(titles: List<String>, selected: Int, scrolled: Boolean, onSelect: (Int) -> Unit) {
    val backdrop = LocalGlassBackdrop.current
    val modifier = Modifier.fillMaxWidth().padding(horizontal = BottomSheetDefaults.insideMargin.width).padding(bottom = 12.dp)
    if (backdrop != null) {
        GlassSegmentedTabRow(
            tabs = titles, selectedIndex = selected, onSelect = onSelect, backdrop = backdrop,
            surfaceAlpha = if (scrolled) 1f else 0f,
            trackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f), modifier = modifier,
        )
    } else {
        TabRow(tabs = titles, selectedTabIndex = selected, onTabSelected = onSelect, modifier = modifier)
    }
}

@Composable
internal fun DetailPage(scroll: ScrollState, padding: PaddingValues, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().fillMaxHeight().verticalScroll(scroll).padding(padding)
            .padding(horizontal = BottomSheetDefaults.insideMargin.width).navigationBarsPadding().padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

/** A missing round or mismatched runtime identity cannot be presented as a shared version. */
private fun commonRuntimeBuild(rounds: List<PerformanceRound>): String? {
    val builds = rounds.map { (it.activity as? ModuleActivityOutcome.Measured)?.value?.runtimeBuild?.takeIf(String::isNotBlank) }
    return builds.distinct().singleOrNull()
}

private data class DetailSelection(val roundIndex: Int, val category: RoundCategory)

@Composable
internal fun DetailGroup(title: String? = null, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column {
        if (title != null) {
            SmallTitle(title, modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp, 8.dp))
        }
        GlassCard(modifier = Modifier.fillMaxWidth(), content = content)
    }
}
