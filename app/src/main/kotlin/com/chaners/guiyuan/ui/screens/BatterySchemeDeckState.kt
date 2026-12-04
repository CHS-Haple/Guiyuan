package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import com.chaners.guiyuan.settings.BatteryBuiltInColorScheme
import com.chaners.guiyuan.settings.BatteryColorSchemeLibrary
import com.chaners.guiyuan.settings.BatteryCustomColorScheme
import kotlinx.coroutines.CoroutineScope
import top.yukonga.miuix.kmp.utils.springAnimateToPage

// Preserve one page-keyed scroll owner and the existing pager navigation effects.
internal data class SchemeDeckContext(
    val library: BatteryColorSchemeLibrary,
    val pages: List<BatterySchemePage>,
    val pager: PagerState,
    val scope: kotlinx.coroutines.CoroutineScope,
    val canCreateCustom: Boolean,
    val scrollStates: Map<String, ScrollState>,
) {
    val currentPage: BatterySchemePage? get() = pages.getOrNull(pager.currentPage)

    fun scrollStateFor(page: BatterySchemePage): ScrollState? = scrollStates[page.key]

    fun currentScrollState(): ScrollState? = currentPage?.let(::scrollStateFor)
}

// Each scheme keeps its own scroll position, independent of pager index identity.
@Composable
internal fun rememberSchemeDeckContext(
    library: BatteryColorSchemeLibrary,
    pages: List<BatterySchemePage>,
    pager: PagerState,
    scope: kotlinx.coroutines.CoroutineScope,
    canCreateCustom: Boolean,
): SchemeDeckContext {
    val scrollStates = pages.associate { page ->
        page.key to key(page.key) { rememberScrollState() }
    }
    return SchemeDeckContext(library, pages, pager, scope, canCreateCustom, scrollStates)
}

// Match the previous page order and keys; a new scheme remains immediately
// before the Add page, so the native Pager's index identity stays unchanged.
internal fun buildSchemeDeckPages(
    customSchemes: List<BatteryCustomColorScheme>,
): List<BatterySchemePage> = buildList {
    add(BatterySchemePage.BuiltIn(BatteryBuiltInColorScheme.HYPEROS))
    add(BatterySchemePage.BuiltIn(BatteryBuiltInColorScheme.IOS))
    add(BatterySchemePage.BuiltIn(BatteryBuiltInColorScheme.LOW_SATURATION))
    customSchemes.forEach { add(BatterySchemePage.Custom(it)) }
    add(BatterySchemePage.Add)
}

@Composable
internal fun BatterySchemeOverviewIndicator(
    pages: List<BatterySchemePage>,
    pagerState: PagerState,
    target: androidx.compose.runtime.MutableIntState,
) {
    BatterySchemeIndicatorRail(
        pages = pages,
        pagerState = pagerState,
        targetPage = target.intValue,
        onPageSelect = { next ->
            if (next != pagerState.currentPage || target.intValue >= 0 || pagerState.isScrollInProgress) {
                target.intValue = next
            }
        },
    )
}

@Composable
internal fun SchemeRequestedPageEffect(
    requestedSchemeKey: String?,
    pageKeys: List<String>,
    pages: List<BatterySchemePage>,
    pager: PagerState,
    onHandled: () -> Unit,
) {
    LaunchedEffect(requestedSchemeKey, pageKeys) {
        val requested = requestedSchemeKey
        if (requested != null) {
            val target = pages.indexOfFirst { it.key == requested }
            if (target >= 0) {
                if (target != pager.currentPage) pager.springAnimateToPage(target)
                onHandled()
            }
        }
    }
}

@Composable
internal fun SchemeDotNavigationEffect(
    target: Int,
    pager: PagerState,
    onSettled: (Int) -> Unit,
) {
    LaunchedEffect(target) {
        if (target >= 0) {
            try {
                pager.springAnimateToPage(target)
            } finally {
                onSettled(target)
            }
        }
    }
}

