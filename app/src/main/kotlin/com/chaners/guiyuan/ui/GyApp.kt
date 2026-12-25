package com.chaners.guiyuan.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import com.chaners.guiyuan.GyApplication
import androidx.compose.ui.Modifier
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.chaners.guiyuan.ui.glass.blockVisualOnlyInput
import top.yukonga.miuix.kmp.anim.folmeSpring
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLayoutDirection
import com.chaners.guiyuan.settings.OnboardingPrefs
import com.chaners.guiyuan.settings.AppLang
import com.chaners.guiyuan.settings.Appearance
import com.chaners.guiyuan.settings.ThemeMode
import com.chaners.guiyuan.system.DiagSnapshot
import com.chaners.guiyuan.ui.navigation.AppRoute
import com.chaners.guiyuan.ui.navigation.appSwipeDismissDirection
import com.chaners.guiyuan.ui.screens.AboutScreen
import com.chaners.guiyuan.ui.screens.AboutPageActions
import com.chaners.guiyuan.ui.screens.ReleaseUpdateScreen
import com.chaners.guiyuan.update.ReleaseUpdateState
import com.chaners.guiyuan.ui.screens.AboutThirdPartyScreen
import com.chaners.guiyuan.ui.screens.OnboardingFlow
import com.chaners.guiyuan.ui.screens.OnboardingConfig
import com.chaners.guiyuan.ui.screens.OnboardingHandlers
import com.chaners.guiyuan.ui.screens.PrivacyPolicyScreen
import com.chaners.guiyuan.ui.screens.TermsOfUseScreen
import com.chaners.guiyuan.ui.screens.StaticScopeScreen
import com.chaners.guiyuan.ui.screens.AppearanceScreen
import com.chaners.guiyuan.ui.screens.AppearanceScreenDisplay
import com.chaners.guiyuan.ui.screens.AppearanceThemeActions
import com.chaners.guiyuan.ui.screens.AppearanceVisualActions
import com.chaners.guiyuan.ui.screens.DiagnosticsScreen
import com.chaners.guiyuan.ui.screens.DebugScreen
import com.chaners.guiyuan.ui.screens.PerformanceTestScreen
import com.chaners.guiyuan.ui.screens.PerformanceHistoryScreen
import com.chaners.guiyuan.ui.screens.PerformanceTaskScreen
import com.chaners.guiyuan.ui.screens.PreviewSandboxScreen
import com.chaners.guiyuan.ui.screens.PreviewSandboxBatteryActions
import com.chaners.guiyuan.ui.screens.PreviewSandboxSimSelectionActions
import com.chaners.guiyuan.ui.screens.PreviewSandboxSim2Actions
import com.chaners.guiyuan.ui.screens.PreviewSandboxSim1Actions
import com.chaners.guiyuan.ui.screens.PreviewSandboxSimActions
import com.chaners.guiyuan.ui.screens.PreviewSandboxNetworkActions
import com.chaners.guiyuan.ui.screens.PreviewSandboxUiActions
import com.chaners.guiyuan.ui.screens.PreviewSandboxActions
import com.chaners.guiyuan.ui.screens.PreviewSandboxDisplay
import com.chaners.guiyuan.ui.screens.PreviewSandboxUiState
import com.chaners.guiyuan.ui.screens.PreviewSandboxUiStateSaver
import com.chaners.guiyuan.ui.screens.previewForPresentation
import com.chaners.guiyuan.ui.screens.selectPreviewNetworkMode
import com.chaners.guiyuan.ui.theme.GyTheme
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.theme.MiuixTheme

// Activity-owned lease and window theme callbacks; route code owns only preview selection.
internal data class AppSandbox(
    val sandboxActive: Boolean,
    val onPreviewThemeChange: (Boolean?) -> Unit,
    val onSandboxToggle: (Boolean, PreviewSandboxUiState) -> Unit,
    val onSandboxUpdate: (PreviewSandboxUiState) -> Unit,
    val onSandboxStop: () -> Unit,
)

internal data class AppSettingsActions(
    val onHotReload: () -> Unit,
    val themeActions: AppearanceThemeActions,
    val visualActions: AppearanceVisualActions,
    val onSwipeBackChange: (Boolean) -> Unit,
    val onLangChange: (AppLang) -> Unit,
    val onIconHiddenChange: (Boolean) -> Unit,
)

@Composable
internal fun GyApp(
    presentation: AppPresentation,
    sandbox: AppSandbox,
    actions: AppSettingsActions,
) {
    val (appearance, _, lang, iconHidden) = presentation
    GyTheme(appearance) {
        val hostActivity = LocalContext.current as? android.app.Activity
        val context = LocalContext.current.applicationContext
        val agreementReviewOnly = remember(context) { OnboardingPrefs.needsAgreementReview(context) }
        var guideDone by remember(context) { mutableStateOf(!OnboardingPrefs.needsOnboarding(context)) }
        // Replacing a MIUIX root entry at the same index discards the old layer immediately.
        // AnimatedContent owns this one-way handoff; the two navigation hosts keep their own stacks.
        val handoff = updateTransition(guideDone, label = "onboardingHandoff")
        val changing = handoff.currentState != guideDone || handoff.isRunning
        handoff.AnimatedContent(
            modifier = Modifier.fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .then(if (changing) Modifier.blockVisualOnlyInput() else Modifier),
            transitionSpec = {
                (fadeIn(tween(durationMillis = 230, delayMillis = 60)) +
                    scaleIn(folmeSpring(damping = 1f, response = 0.55f), initialScale = 1.3f))
                    .togetherWith(fadeOut(tween(durationMillis = 360)))
            },
        ) { done ->
            if (done) {
                MainApp(presentation, sandbox, actions)
            } else {
                OnboardingFlow(
                    config = OnboardingConfig(lang, iconHidden, appearance.swipeBack, agreementReviewOnly),
                    handlers = OnboardingHandlers(
                        onLangChange = actions.onLangChange,
                        onIconHiddenChange = actions.onIconHiddenChange,
                        onComplete = {
                            if (!guideDone) {
                                OnboardingPrefs.completeOnboarding(context)
                                guideDone = true
                            }
                        },
                        onExit = { if (!guideDone) hostActivity?.finish() },
                    ),
                    active = !guideDone,
                    completionModifier = Modifier.animateEnterExit(
                        exit = scaleOut(
                            animationSpec = folmeSpring(damping = 1f, response = 0.36f),
                            targetScale = 0.8f,
                        ),
                    ),
                )
            }
        }
        NavigationBackHandler(
            state = rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled = changing,
            onBackCompleted = {},
        )
    }
}

// A snapshot of Activity-provided presentation settings, not a second settings owner.
internal data class AppPresentation(
    val appearance: Appearance,
    val dark: Boolean,
    val lang: AppLang,
    val iconHidden: Boolean,
)

/** One owner of the main route stack and the Appearance visit identity. */
private class MainNavigation(val backStack: NavBackStack, private val cancelTaskIfBusy: () -> Boolean) {
    var appearanceVisit by mutableIntStateOf(0)
        private set
    var historySelecting by mutableStateOf(false)

    val currentRoute get() = backStack.lastOrNull()

    fun navigate(route: AppRoute) {
        if (route in backStack) return
        if (route == AppRoute.Appearance) appearanceVisit++
        backStack.add(route)
    }

    fun back() {
        if (currentRoute == AppRoute.PerformanceHistory && historySelecting) {
            historySelecting = false
            return
        }
        if (currentRoute is AppRoute.PerformanceTask && cancelTaskIfBusy()) return
        if (backStack.size > 1) backStack.removeLastOrNull()
    }
}

@Composable
private fun MainApp(
    presentation: AppPresentation,
    sandbox: AppSandbox,
    actions: AppSettingsActions,
) {
    val hostActivity = LocalContext.current as? android.app.Activity
    val previewSelection = rememberSaveable(stateSaver = PreviewSandboxUiStateSaver) {
        mutableStateOf(PreviewSandboxUiState())
    }
    val previewState = previewSelection.value.previewForPresentation()
    LaunchedEffect(previewState) {
        if (sandbox.sandboxActive) sandbox.onSandboxUpdate(previewState)
    }

    val backStack = rememberNavBackStack<AppRoute>(AppRoute.Home)
    val app = LocalContext.current.applicationContext as GyApplication
    val updates = app.releaseUpdates
    val navigation = remember(backStack, app) {
        MainNavigation(backStack) {
            val session = app.performanceSession
            if (session.busy.value) {
                session.cancel()
                true
            } else false
        }
    }
    val currentRoute = navigation.currentRoute
    val taskBusy = if (currentRoute is AppRoute.PerformanceTask) {
        app.performanceSession.busy.collectAsState().value
    } else false
    DisposableEffect(currentRoute) {
        onDispose {
            if (currentRoute == AppRoute.PreviewSandbox) sandbox.onSandboxStop()
        }
    }
    val swipeBack = appSwipeDismissDirection(presentation.appearance.swipeBack, LocalLayoutDirection.current)
    // Re-evaluate on configuration changes; only multi-window loses the outer screen corner.
    LocalConfiguration.current
    val navCornerRadius = if (hostActivity?.isInMultiWindowMode == true) 0.dp else rememberNavSystemCornerRadius()
    val diagnostics = remember { mutableStateOf<DiagSnapshot?>(null) }
    NavDisplay(
        backStack = backStack,
        onBack = navigation::back,
        transition = NavTransitions.MiuixDefault,
        effects = NavDisplayEffects(
            cornerClipRadius = navCornerRadius,
            backdropColor = MiuixTheme.colorScheme.surface,
        ),
    ) {
        registerHomeRoute(presentation, previewSelection, navigation, actions, updates)
        registerAppearanceRoute(presentation, navigation, swipeBack, actions)
        registerPreviewSandboxRoute(presentation, sandbox, previewSelection, navigation, swipeBack)
        registerInformationRoutes(navigation, swipeBack, updates)
        registerDiagnosticsRoutes(navigation, swipeBack, diagnostics, taskBusy)
        registerOnboardingRoute(presentation, navigation, swipeBack, actions)
    }
}

private fun NavEntryBuilder.registerOnboardingRoute(
    presentation: AppPresentation,
    navigation: MainNavigation,
    swipeBack: NavSwipeDirection,
    actions: AppSettingsActions,
) {
    entry<AppRoute.Onboarding>(swipeDismiss = swipeBack) {
        OnboardingFlow(
            config = OnboardingConfig(presentation.lang, presentation.iconHidden, presentation.appearance.swipeBack),
            handlers = OnboardingHandlers(
                onLangChange = actions.onLangChange,
                onIconHiddenChange = actions.onIconHiddenChange,
                onComplete = navigation::back,
                onExit = navigation::back,
            ),
        )
    }
}

private fun NavEntryBuilder.registerHomeRoute(
    presentation: AppPresentation,
    previewSelection: MutableState<PreviewSandboxUiState>,
    navigation: MainNavigation,
    actions: AppSettingsActions,
    updates: ReleaseUpdateState,
) {
    entry<AppRoute.Home> {
        MainHub(
            updates = updates,
            inputs = MainHubInputs(
                presentation.appearance, presentation.dark, presentation.lang,
                presentation.iconHidden, previewSelection.value.previewForPresentation(),
                foreground = navigation.currentRoute == AppRoute.Home,
            ),
            callbacks = MainHubCallbacks(
                onHotReload = actions.onHotReload,
                onLangChange = actions.onLangChange,
                onIconHiddenChange = actions.onIconHiddenChange,
                onSwipeBackChange = actions.onSwipeBackChange,
                onNavigate = navigation::navigate,
            ),
        )
    }
}

private fun NavEntryBuilder.registerAppearanceRoute(
    presentation: AppPresentation,
    navigation: MainNavigation,
    swipeBack: NavSwipeDirection,
    actions: AppSettingsActions,
) {
    entry<AppRoute.Appearance>(swipeDismiss = swipeBack) {
        AppearanceScreen(
            display = AppearanceScreenDisplay(
                appearance = presentation.appearance,
                dark = presentation.dark,
                previewVisitId = navigation.appearanceVisit,
            ),
            themeActions = actions.themeActions,
            visualActions = actions.visualActions,
            onBack = navigation::back,
        )
    }
}

private fun NavEntryBuilder.registerPreviewSandboxRoute(
    presentation: AppPresentation,
    sandbox: AppSandbox,
    previewSelection: MutableState<PreviewSandboxUiState>,
    navigation: MainNavigation,
    swipeBack: NavSwipeDirection,
) {
    entry<AppRoute.PreviewSandbox>(
        transition = NavTransitions.Expansion,
        swipeDismiss = swipeBack,
    ) {
        PreviewSandboxRoute(
            appearance = presentation.appearance,
            display = PreviewSandboxDisplay(previewSelection.value.previewForPresentation(), sandbox.sandboxActive, presentation.dark),
            sandbox = sandbox,
            selection = previewSelection,
            onBack = navigation::back,
        )
    }
}

private fun NavEntryBuilder.registerInformationRoutes(
    navigation: MainNavigation,
    swipeBack: NavSwipeDirection,
    updates: ReleaseUpdateState,
) {
    entry<AppRoute.About>(swipeDismiss = swipeBack) {
        AboutScreen(
            onBack = navigation::back,
            actions = AboutPageActions(
                onOpenThirdParty = { navigation.navigate(AppRoute.AboutThirdParty) },
                onOpenPrivacy = { navigation.navigate(AppRoute.PrivacyPolicy) },
                onOpenTerms = { navigation.navigate(AppRoute.TermsOfUse) },
                onOpenScopes = { navigation.navigate(AppRoute.StaticScopes) },
                onOpenUpdates = { navigation.navigate(AppRoute.ReleaseUpdates) },
            ),
        )
    }
    entry<AppRoute.ReleaseUpdates>(swipeDismiss = swipeBack) {
        ReleaseUpdateScreen(updates, navigation::back)
    }
    entry<AppRoute.PrivacyPolicy>(swipeDismiss = swipeBack) {
        PrivacyPolicyScreen(onBack = navigation::back)
    }
    entry<AppRoute.TermsOfUse>(swipeDismiss = swipeBack) {
        TermsOfUseScreen(onBack = navigation::back)
    }
    entry<AppRoute.AboutThirdParty>(swipeDismiss = swipeBack) {
        AboutThirdPartyScreen(onBack = navigation::back)
    }
    entry<AppRoute.StaticScopes>(swipeDismiss = swipeBack) {
        StaticScopeScreen(onBack = navigation::back)
    }
}

private fun NavEntryBuilder.registerDiagnosticsRoutes(
    navigation: MainNavigation,
    swipeBack: NavSwipeDirection,
    diagnostics: MutableState<DiagSnapshot?>,
    taskBusy: Boolean,
) {
    entry<AppRoute.Debug>(swipeDismiss = swipeBack) {
        DebugScreen(
            onBack = navigation::back,
            onOpenDiagnostics = { navigation.navigate(AppRoute.Diagnostics) },
            onOpenPerformance = { navigation.navigate(AppRoute.PerformanceTest) },
            onOpenOnboarding = { navigation.navigate(AppRoute.Onboarding) },
        )
    }
    entry<AppRoute.PerformanceTest>(swipeDismiss = swipeBack) {
        PerformanceTestScreen(
            onBack = navigation::back,
            onOpenTask = { navigation.navigate(AppRoute.PerformanceTask(it)) },
            onOpenHistory = { navigation.navigate(AppRoute.PerformanceHistory) },
        )
    }
    entry<AppRoute.PerformanceHistory>(swipeDismiss = if (navigation.historySelecting) NavSwipeDirection.None else swipeBack) {
        PerformanceHistoryScreen(
            onBack = navigation::back,
            selecting = navigation.historySelecting,
            onSelectingChange = { navigation.historySelecting = it },
        )
    }
    entry<AppRoute.PerformanceTask>(swipeDismiss = if (taskBusy) NavSwipeDirection.None else swipeBack) { route ->
        NavigationBackHandler(
            state = rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled = taskBusy,
            onBackCompleted = navigation::back,
        )
        PerformanceTaskScreen(showResult = route.showResult, onBack = navigation::back)
    }
    entry<AppRoute.Diagnostics>(swipeDismiss = swipeBack) {
        DiagnosticsScreen(
            onBack = navigation::back,
            cachedSnapshot = diagnostics.value,
            onSnapshot = { diagnostics.value = it },
        )
    }
}

/** The navigation entry owns its temporary theme override; the activity owns the live lease. */
@Composable
private fun PreviewSandboxRoute(
    appearance: Appearance,
    display: PreviewSandboxDisplay,
    sandbox: AppSandbox,
    selection: MutableState<PreviewSandboxUiState>,
    onBack: () -> Unit,
) {
    var sandboxDark by remember { mutableStateOf<Boolean?>(null) }
    val previewDark = sandboxDark ?: display.dark
    DisposableEffect(previewDark) {
        sandbox.onPreviewThemeChange(previewDark)
        onDispose { sandbox.onPreviewThemeChange(null) }
    }
    GyTheme(
        appearance = appearance,
        themeMode = if (previewDark) ThemeMode.Dark else ThemeMode.Light,
    ) {
        PreviewSandboxScreen(
            display = display.copy(dark = previewDark),
            actions = previewSandboxActions(
                ui = PreviewSandboxUiActions(
                    onParasiteChange = sandbox.onSandboxToggle,
                    onToggleTheme = { sandboxDark = !previewDark },
                    onBack = {
                        sandbox.onSandboxStop()
                        onBack()
                    },
                ),
                selection = selection,
            ),
        )
    }
}

// Field actions edit the existing route-owned selection, never the projected state.
private fun previewSandboxActions(
    ui: PreviewSandboxUiActions,
    selection: MutableState<PreviewSandboxUiState>,
): PreviewSandboxActions = PreviewSandboxActions(
    ui = ui,
    network = PreviewSandboxNetworkActions(
        onAirplaneModeChange = { selection.value = selection.value.copy(airplaneMode = it) },
        onNetworkModeChange = { selection.value = selection.value.selectPreviewNetworkMode(it) },
        onWifiStateChange = { selection.value = selection.value.copy(wifiState = it) },
        onWifiSignalLevelChange = { selection.value = selection.value.copy(wifiSignalLevel = it) },
        onWifiStandardChange = { selection.value = selection.value.copy(wifiStandard = it) },
        onNetworkActivityChange = { selection.value = selection.value.copy(networkActivity = it) },
        onVpnVisibleChange = { selection.value = selection.value.copy(vpnVisible = it) },
    ),
    sims = PreviewSandboxSimActions(
        first = PreviewSandboxSim1Actions(
            onMobileNetworkChange = { selection.value = selection.value.copy(mobileNetwork = it) },
            onMobileSignalLevelChange = { selection.value = selection.value.copy(mobileSignalLevel = it) },
        ),
        second = PreviewSandboxSim2Actions(
            onSim2SignalLevelChange = { selection.value = selection.value.copy(sim2SignalLevel = it) },
            onSim2NetworkChange = { selection.value = selection.value.copy(sim2MobileNetwork = it) },
        ),
        selection = PreviewSandboxSimSelectionActions(
            onDataSimChange = { selection.value = selection.value.copy(dataSim = it) },
            onSimCardsChange = { selection.value = selection.value.copy(simCards = it) },
        ),
    ),
    battery = PreviewSandboxBatteryActions(
        onBatteryPercentChange = { selection.value = selection.value.copy(batteryPercent = it) },
        onBatteryModeChange = { selection.value = selection.value.copy(batteryMode = it) },
        onChargingStateChange = { selection.value = selection.value.copy(chargingState = it) },
    ),
)
