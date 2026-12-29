package com.chaners.guiyuan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.chaners.guiyuan.R
import com.chaners.guiyuan.settings.Appearance
import com.chaners.guiyuan.settings.PaletteSource
import com.chaners.guiyuan.settings.PaletteSeedPreset
import com.chaners.guiyuan.settings.LiquidMode
import com.chaners.guiyuan.settings.NavContent
import com.chaners.guiyuan.settings.NavStyle
import com.chaners.guiyuan.settings.ThemeMode
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

internal data class AppearanceThemeActions(
    val onThemeChange: (ThemeMode) -> Unit,
    val onDynamicChange: (Boolean) -> Unit,
    val onPaletteSourceChange: (PaletteSource) -> Unit,
    val onPaletteSeedPresetChange: (PaletteSeedPreset) -> Unit,
    val onColorSpecChange: (ThemeColorSpec) -> Unit,
    val onPaletteStyleChange: (ThemePaletteStyle) -> Unit,
)

internal data class AppearanceStyleActions(
    val onTopBarProgressiveBlurChange: (Boolean) -> Unit,
    val onUiScaleChange: (Int) -> Unit,
)

internal data class AppearanceNavigationActions(
    val onNavEnabledChange: (Boolean) -> Unit,
    val onNavStyleChange: (NavStyle) -> Unit,
    val onNavTouchExtensionChange: (Boolean) -> Unit,
    val onNavContentChange: (NavContent) -> Unit,
    val onLiquidModeChange: (LiquidMode) -> Unit,
)

internal data class AppearanceVisualActions(
    val style: AppearanceStyleActions,
    val navigation: AppearanceNavigationActions,
)

internal data class AppearanceScaleUiState(
    val slider: MutableFloatState,
    val editor: IntegerEditor,
)

internal data class AppearanceScreenDisplay(
    val appearance: Appearance,
    val dark: Boolean,
    val previewVisitId: Int,
)

@Composable
internal fun AppearanceScreen(
    display: AppearanceScreenDisplay,
    themeActions: AppearanceThemeActions,
    visualActions: AppearanceVisualActions,
    onBack: () -> Unit,
) {
    val (appearance, dark, previewVisitId) = display
    val scaleState = AppearanceScaleUiState(
        slider = remember(appearance.uiScalePercent) {
            mutableFloatStateOf(appearance.uiScalePercent.toFloat())
        },
        editor = rememberIntegerEditor(),
    )
    SettingsPage(
        title = stringResource(R.string.appearance_title),
        onBack = onBack,
        overlay = {
            IntegerInputDialog(
                editor = scaleState.editor,
                model = IntegerInputModel(
                    title = stringResource(R.string.ui_scale_title),
                    summary = stringResource(R.string.percent_input_range, 80, 110),
                    range = 80..110,
                    suffix = "%",
                ),
                onConfirm = { percent ->
                    if (percent != appearance.uiScalePercent) visualActions.style.onUiScaleChange(percent)
                },
            )
        },
        scrollContent = {
            // Key only the mini-preview, not the page or its edited settings.
            key(previewVisitId) {
                AppearanceThemePreview(appearance = appearance, dark = dark)
            }
            appearanceThemeSection(appearance, themeActions)
            appearanceVisualSection(appearance, visualActions, scaleState)
        },
    )
}
