package com.chaners.guiyuan.ui.screens

import androidx.compose.animation.AnimatedVisibility
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import top.yukonga.miuix.kmp.glass.glassSearchBarTransition
import top.yukonga.miuix.kmp.glass.rememberGlassSearchBarAlpha
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.TooltipBox
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import com.chaners.guiyuan.ui.HubPageSearch
import com.chaners.guiyuan.ui.LocalTopBarProgressiveBlur
import com.chaners.guiyuan.ui.LocalGlassRailProgress
import com.chaners.guiyuan.ui.LocalGlassBackdrop
import com.chaners.guiyuan.ui.components.topBarBackdropSource
import com.chaners.guiyuan.ui.layout.pageContentPadding
import com.chaners.guiyuan.ui.layout.pageScrollEffects
import com.chaners.guiyuan.ui.layout.rememberOverscrollCallback
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.offset
import androidx.compose.ui.platform.LocalDensity
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBarAdapter
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.chaners.guiyuan.ui.glass.GlassTopAppBar
import com.chaners.guiyuan.ui.glass.glassWindowInsets
import com.chaners.guiyuan.ui.glass.glassBarInsets
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import com.chaners.guiyuan.ui.glass.GlassIconButton
import top.yukonga.miuix.kmp.material.GlassShadows
import com.chaners.guiyuan.ui.glass.popupShadowOutsets
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

@Composable
internal fun AnimatedPreferenceGroup(
    visible: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        Column(content = content)
    }
}

@OptIn(ExperimentalScrollBarApi::class)
@Composable
internal fun HubPage(
    title: String,
    bottomContentPadding: Dp,
    pageSearch: HubPageSearch? = null,
    overlay: @Composable () -> Unit = {},
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    val search = pageSearch?.state
    val searchInNavigationBar = pageSearch?.inNavigationBar == true
    val scroll = rememberHubPageScroll(search)
    val (filtering, listState, scrollBehavior, browsingScroll, indicator) = scroll
    val canScroll = listState.canScrollBackward || listState.canScrollForward
    val railProgress = LocalGlassRailProgress.current
    val safeInsets = glassWindowInsets()
    val searchInsets = remember(safeInsets) { safeInsets.glassBarInsets().only(WindowInsetsSides.Top) }
    val searchClearance: () -> Dp = remember(railProgress) {
        {
            (GlassNavigationRailDefaults.CollapsedTop + GlassNavigationRailDefaults.CollapsedHeight + 4.dp) *
                (1f - railProgress())
        }
    }
    val density = LocalDensity.current
    val onOverscrollChanged = rememberOverscrollCallback(scrollBehavior)
    val topBarBackdrop = if (isRuntimeShaderSupported()) {
        rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    } else null
    val searchExpanded = search?.active == true
    val searchMotion = rememberOs4SearchMotion(searchExpanded)
    var revealTitleOnExit by remember { mutableStateOf(false) }
    // Navigation may open search directly; clear any title-reveal flag from its previous exit.
    LaunchedEffect(searchExpanded) { if (searchExpanded) revealTitleOnExit = false }
    val titleReveal = rememberOs4TitleReveal(
        expanded = searchExpanded,
        exitNeedsReveal = revealTitleOnExit,
        motion = searchMotion,
        collapsed = browsingScroll.state.collapsedFraction >= 1f,
    )
    val barAlpha = rememberGlassSearchBarAlpha(searchExpanded)
    // Search shadow follows its surface material transition; geometry has its own motion.
    val searchMaterial = animateFloatAsState(
        targetValue = if (listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f) 1f else 0f,
        animationSpec = GlassMotion.topBarButtonFloat(),
        label = "os4SearchMaterial",
    )
    // Match the upstream search transition on the entire action, not only the glyph.
    // Preserve the native Regular glass shadow's drawing outsets while it fades.
    val searchActionOutsets = remember(density) {
        with(density) { popupShadowOutsets(GlassShadows.Regular) }
    }
    val searchAction: @Composable RowScope.() -> Unit = {
        if (search != null && !searchInNavigationBar) {
            val label = stringResource(R.string.feature_search)
            val ready = !search.active && !searchMotion.mounted
            TooltipBox(text = label, enabled = ready) {
                Box(
                    Modifier
                        .graphicsLayer {
                            alpha = barAlpha.value
                            outsets = searchActionOutsets
                        }
                        .then(if (ready) Modifier else Modifier.clearAndSetSemantics {}),
                ) {
                    GlassIconButton(onClick = { if (ready) { revealTitleOnExit = false; search.open() } }) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Search, defaultSize = 28.dp),
                            contentDescription = label,
                        )
                    }
                }
            }
        }
    }
    CompositionLocalProvider(LocalGlassBackdrop provides topBarBackdrop) {
    Scaffold(
        topBar = {
            Box(Modifier.fillMaxWidth()) {
                GlassTopAppBar(
                    // The published transition owns foreground scale/blur/fade; the
                    // independently placed search action keeps its own opacity because
                    // the native title layout still clips glass button shadows.
                    contentModifier = Modifier.glassSearchBarTransition(
                        expanded = searchExpanded,
                        barAlpha = { barAlpha.value },
                    ),
                    progressiveBlur = LocalTopBarProgressiveBlur.current,
                    title = if (searchMotion.mounted && searchExpanded) "" else title,
                    titleAlpha = { titleReveal.value * railProgress() },
                    largeTitle = title,
                    compact = filtering,
                    isContentScrolled = listState.canScrollBackward,
                    backdrop = topBarBackdrop,
                    scrollBehavior = scrollBehavior,
                    actions = searchAction,
                    unclippedActions = search != null && !searchInNavigationBar,
                )
                if (search != null && searchMotion.mounted) {
                    // Measure the collapsed capsule clearance so the Scaffold reserves it for results.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .windowInsetsPadding(searchInsets)
                            .padding(horizontal = GlassSearchOverlayDefaults.HorizontalPadding)
                            .padding(top = GlassSearchOverlayDefaults.VerticalPadding)
                            .layout { measurable, constraints ->
                                val top = searchClearance().roundToPx().coerceIn(0, constraints.maxHeight)
                                val placeable = measurable.measure(constraints.offset(vertical = -top))
                                layout(placeable.width, placeable.height + top) {
                                    placeable.placeRelative(0, top)
                                }
                            },
                    ) {
                        Os4SearchMode(
                            motion = searchMotion,
                            search = search,
                            backdrop = topBarBackdrop,
                            materialProgress = searchMaterial,
                            onClose = {
                                // Record which title was covered before close() clears the query.
                                revealTitleOnExit = search.filtering || browsingScroll.state.collapsedFraction >= 1f
                                search.close()
                            },
                        )
                    }
                }
            }
        },
    ) { paddingValues ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .topBarBackdropSource(topBarBackdrop),
        ) {
            val contentPadding = pageContentPadding(
                innerPadding = paddingValues,
                outerBottomPadding = bottomContentPadding,
                extraBottom = 12.dp,
            )
            LazyColumn(
                state = listState,
                overscrollEffect = if (canScroll) null else rememberOverscrollEffect(),
                modifier =
                    Modifier
                        .fillMaxSize()
                        .pageScrollEffects(scrollBehavior, canScroll, canScroll, onOverscrollChanged),
                contentPadding = contentPadding,
                content = content,
            )
            VerticalScrollBar(
                adapter = indicator,
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                trackPadding = contentPadding,
                topAppBarScrollBehavior = scrollBehavior,
            )
        }

        overlay()
    }
    }
}

/** Pair each browse/search mode with its own scroll state, adapter and title behavior. */
@OptIn(ExperimentalScrollBarApi::class)
private data class HubPageScroll(
    val filtering: Boolean,
    val listState: LazyListState,
    val scrollBehavior: ScrollBehavior,
    val browsingScroll: ScrollBehavior,
    val indicator: ScrollBarAdapter,
)

@OptIn(ExperimentalScrollBarApi::class)
@Composable
private fun rememberHubPageScroll(search: PageSearch?): HubPageScroll {
    // Browsing and filtered results must not overwrite each other's scroll position.
    val browsingState = rememberLazyListState()
    val resultsState = rememberLazyListState()
    // A rotation invalidates row heights; search has separate list and cache owners.
    val orientation = LocalConfiguration.current.orientation
    val browsingIndicator = rememberStableScrollAdapter(browsingState, orientation)
    val resultsIndicator = rememberStableScrollAdapter(resultsState, search?.query to orientation)
    val filtering = search?.filtering == true
    val listState = if (filtering) resultsState else browsingState
    val browsingScroll = MiuixScrollBehavior()
    val resultsScroll = MiuixScrollBehavior()
    val scrollBehavior = if (filtering) resultsScroll else browsingScroll
    LaunchedEffect(filtering, search?.query) {
        if (filtering) {
            resultsState.requestScrollToItem(0)
        }
    }
    return HubPageScroll(
        filtering, listState, scrollBehavior, browsingScroll,
        if (filtering) resultsIndicator else browsingIndicator,
    )
}
