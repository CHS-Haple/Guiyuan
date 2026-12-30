package com.chaners.guiyuan.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.pager.PagerState
import com.chaners.guiyuan.settings.AppLang
import com.chaners.guiyuan.ui.navigation.AppRoute
import com.chaners.guiyuan.ui.screens.PageSearch
import com.chaners.guiyuan.ui.screens.PreviewSandboxUiState
import top.yukonga.miuix.kmp.basic.SnackbarHostState

internal data class HubPageSearch(
    val state: PageSearch,
    val inNavigationBar: Boolean,
)

internal data class HubPagerScope(
    val pagerState: PagerState,
    val bottomPadding: PaddingValues,
    val snackbar: SnackbarHostState,
    val selectedPage: Int,
    val search: HubPageSearch,
)

internal data class HubPagerUser(
    val lang: AppLang,
    val iconHidden: Boolean,
    val swipeBackEnabled: Boolean,
    val preview: PreviewSandboxUiState,
)

internal data class HubPagerRuntime(
    val hotReloadInProgress: Boolean,
    val restartInProgress: Boolean,
    val scopeRequestInProgress: Boolean,
    val hotReloadInNavigation: Boolean,
)

internal data class HubRuntimeActions(
    val restart: () -> Unit,
    val requestScope: () -> Unit,
    val hotReload: () -> Unit,
)

internal data class HubSettingsActions(
    val changeLang: (AppLang) -> Unit,
    val changeIconHidden: (Boolean) -> Unit,
    val changeSwipeBack: (Boolean) -> Unit,
    val navigate: (AppRoute) -> Unit,
)

internal data class HubPagerBindings(
    val scope: HubPagerScope,
    val user: HubPagerUser,
    val runtime: HubPagerRuntime,
    val runtimeActions: HubRuntimeActions,
    val settingsActions: HubSettingsActions,
)
