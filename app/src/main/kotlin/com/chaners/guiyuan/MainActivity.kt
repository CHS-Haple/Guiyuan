package com.chaners.guiyuan

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.settings.AppLang
import com.chaners.guiyuan.settings.AppPlatform
import com.chaners.guiyuan.settings.ThemeMode
import com.chaners.guiyuan.settings.Appearance
import com.chaners.guiyuan.settings.AppearanceRepo
import com.chaners.guiyuan.settings.PaletteSource
import com.chaners.guiyuan.settings.PaletteSeedPreset
import com.chaners.guiyuan.settings.LiquidMode
import com.chaners.guiyuan.settings.NavContent
import com.chaners.guiyuan.settings.NavStyle
import com.chaners.guiyuan.ui.LocalTopBarProgressiveBlur
import com.chaners.guiyuan.ui.AppSandbox
import com.chaners.guiyuan.ui.AppPresentation
import com.chaners.guiyuan.ui.AppSettingsActions
import com.chaners.guiyuan.ui.GyApp
import com.chaners.guiyuan.ui.screens.AppearanceThemeActions
import com.chaners.guiyuan.ui.screens.AppearanceStyleActions
import com.chaners.guiyuan.ui.screens.AppearanceNavigationActions
import com.chaners.guiyuan.ui.screens.AppearanceVisualActions
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        (application as GyApplication).onPerformanceHostStarted()
    }

    // The shade can pause but does not stop the Activity.
    override fun onStop() {
        (application as GyApplication).stopSandbox()
        super.onStop()
        (application as GyApplication).onPerformanceHostStopped()
    }

    override fun onResume() {
        super.onResume()
        (application as GyApplication).refreshXposedStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val initialDark =
            resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                Color.TRANSPARENT,
                Color.TRANSPARENT,
            ) { initialDark },
            navigationBarStyle = SystemBarStyle.auto(
                Color.TRANSPARENT,
                Color.TRANSPARENT,
            ) { initialDark },
        )
        window.isNavigationBarContrastEnforced = false

        val repo = AppearanceRepo(applicationContext)
        val initialLang = AppPlatform.language(this)
        val initialIconHidden = AppPlatform.iconHidden(this)

        setContent { AppContent(repo, initialLang, initialIconHidden) }
    }

    @Composable
    private fun AppContent(
        repo: AppearanceRepo,
        initialLang: AppLang,
        initialIconHidden: Boolean,
    ) {
        val appearance by repo.settings.collectAsState(initial = Appearance())
        val sandboxActive by (application as GyApplication).sandboxActive.collectAsState()
        val scope = rememberCoroutineScope()
        val sysDark = isSystemInDarkTheme()
        val dark =
            when (appearance.theme) {
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
                ThemeMode.System -> sysDark
            }
        // Sandbox only overrides this Activity window; never the saved app theme.
        var previewBarDark by remember { mutableStateOf<Boolean?>(null) }
        var lang by remember {
            mutableStateOf(initialLang)
        }
        var iconHidden by remember {
            mutableStateOf(initialIconHidden)
        }

        DisposableEffect(previewBarDark, dark) {
            updateBarIcons(previewBarDark ?: dark)
            onDispose { }
        }

        ScaledAppEnvironment(
            uiScalePercent = appearance.uiScalePercent,
            progressiveBlur = appearance.topBarProgressiveBlur,
        ) {
            GyApp(
                presentation = AppPresentation(appearance, dark, lang, iconHidden),
                sandbox = sandboxActions(sandboxActive) { previewBarDark = it },
                actions = appSettingsActions(
                    repo = repo,
                    scope = scope,
                    onLangChange = { language ->
                        if (language != lang) {
                            lang = language
                            AppPlatform.setLanguage(this, language)
                        }
                    },
                    onIconHiddenChange = { hidden ->
                        AppPlatform.setIconHidden(this, hidden)
                        iconHidden = hidden
                    },
                ),
            )
        }
    }

    /** Keep the application as the sole sandbox-lease writer. */
    private fun sandboxActions(
        active: Boolean,
        onPreviewThemeChange: (Boolean?) -> Unit,
    ): AppSandbox = AppSandbox(
        onPreviewThemeChange = onPreviewThemeChange,
        sandboxActive = active,
        onSandboxToggle = { enabled, state ->
            val app = application as GyApplication
            if (enabled) app.startSandbox(state) else app.stopSandbox()
        },
        onSandboxUpdate = { (application as GyApplication).updateSandbox(it) },
        onSandboxStop = { (application as GyApplication).stopSandbox() },
    )

    /** Appearance settings and platform state retain their existing writers. */
    private fun appSettingsActions(
        repo: AppearanceRepo,
        scope: CoroutineScope,
        onLangChange: (AppLang) -> Unit,
        onIconHiddenChange: (Boolean) -> Unit,
    ): AppSettingsActions = AppSettingsActions(
        onHotReload = { (application as GyApplication).hotReloadSysUi() },
        themeActions = appearanceThemeActions(repo, scope),
        visualActions = appearanceVisualActions(repo, scope),
        onSwipeBackChange = { enabled -> scope.launch { repo.setSwipeBack(enabled) } },
        onLangChange = onLangChange,
        onIconHiddenChange = onIconHiddenChange,
    )

    private fun updateBarIcons(dark: Boolean) {
        val lightBarsMask =
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(
            if (dark) 0 else lightBarsMask,
            lightBarsMask,
        )
    }
}

@Composable
private fun ScaledAppEnvironment(
    uiScalePercent: Int,
    progressiveBlur: Boolean,
    content: @Composable () -> Unit,
) {
    val systemDensity = LocalDensity.current
    val uiDensity = remember(systemDensity, uiScalePercent) {
        Density(
            systemDensity.density * uiScalePercent / 100f,
            systemDensity.fontScale,
        )
    }
    // Match window DP dimensions to the same density used by the UI.
    // MIUIX sheets cap their height against WindowInfo.containerDpSize.
    val nativeWindow = LocalWindowInfo.current
    val uiWindow = remember(nativeWindow, uiDensity) {
        object : WindowInfo by nativeWindow {
            override val containerDpSize: DpSize
                get() {
                    val size = nativeWindow.containerSize
                    return DpSize(
                        (size.width / uiDensity.density).dp,
                        (size.height / uiDensity.density).dp,
                    )
                }
        }
    }
    CompositionLocalProvider(
        LocalDensity provides uiDensity,
        LocalWindowInfo provides uiWindow,
        LocalTopBarProgressiveBlur provides progressiveBlur,
    ) {
        content()
    }
}

private fun appearanceThemeActions(repo: AppearanceRepo, scope: CoroutineScope): AppearanceThemeActions =
    AppearanceThemeActions(
        onThemeChange = { mode ->
            scope.launch { repo.setTheme(mode) }
        },
        onDynamicChange = { enabled ->
            scope.launch { repo.setDynamicColor(enabled) }
        },
        onPaletteSourceChange = { source: PaletteSource ->
            scope.launch { repo.setPaletteSource(source) }
        },
        onPaletteSeedPresetChange = { preset: PaletteSeedPreset ->
            scope.launch { repo.setPaletteSeedPreset(preset) }
        },
        onColorSpecChange = { spec: ThemeColorSpec ->
            scope.launch { repo.setColorSpec(spec) }
        },
        onPaletteStyleChange = { style: ThemePaletteStyle ->
            scope.launch { repo.setPaletteStyle(style) }
        },
    )

private fun appearanceVisualActions(repo: AppearanceRepo, scope: CoroutineScope): AppearanceVisualActions =
    AppearanceVisualActions(
        style = AppearanceStyleActions(
            onTopBarProgressiveBlurChange = { enabled ->
                scope.launch { repo.setTopBarProgressiveBlur(enabled) }
            },
            onUiScaleChange = { percent ->
                scope.launch { repo.setUiScalePercent(percent) }
            },
        ),
        navigation = AppearanceNavigationActions(
            onNavEnabledChange = { enabled ->
                scope.launch { repo.setNavEnabled(enabled) }
            },
            onNavStyleChange = { style: NavStyle ->
                scope.launch { repo.setNavStyle(style) }
            },
            onNavTouchExtensionChange = { enabled ->
                scope.launch { repo.setNavTouchExtension(enabled) }
            },
            onNavContentChange = { content: NavContent ->
                scope.launch { repo.setNavContent(content) }
            },
            onLiquidModeChange = { mode: LiquidMode ->
                scope.launch { repo.setLiquidMode(mode) }
            },
        ),
    )
