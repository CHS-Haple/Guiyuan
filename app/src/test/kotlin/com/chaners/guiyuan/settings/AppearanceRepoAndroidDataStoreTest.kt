package com.chaners.guiyuan.settings

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

/** The actual DataStore writer must survive a repository recreation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class AppearanceRepoAndroidDataStoreTest {
    @Test
    fun appearanceChoicesRoundTripThroughRealDataStore() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val repo = AppearanceRepo(context)
        assertEquals(Appearance(), repo.settings.first())

        repo.setTheme(ThemeMode.Dark)
        repo.setTopBarProgressiveBlur(false)
        repo.setDynamicColor(true)
        repo.setPaletteSource(PaletteSource.PRESET)
        repo.setPaletteSeedPreset(PaletteSeedPreset.GREEN)
        repo.setColorSpec(ThemeColorSpec.Spec2025)
        repo.setPaletteStyle(ThemePaletteStyle.Vibrant)
        repo.setNavEnabled(false)
        repo.setNavTouchExtension(false)
        repo.setNavStyle(NavStyle.Liquid)
        repo.setNavContent(NavContent.IconOnly)
        repo.setLiquidMode(LiquidMode.Clear)
        repo.setSwipeBack(false)
        repo.setUiScalePercent(140)

        val reopened = AppearanceRepo(context)
        assertEquals(
            Appearance(
                theme = ThemeMode.Dark,
                topBarProgressiveBlur = false,
                dynamicColor = true,
                paletteSource = PaletteSource.PRESET,
                paletteSeedPreset = PaletteSeedPreset.GREEN,
                colorSpec = ThemeColorSpec.Spec2025,
                paletteStyle = ThemePaletteStyle.Vibrant,
                navEnabled = false,
                navTouchExtension = false,
                navStyle = NavStyle.Liquid,
                navContent = NavContent.IconOnly,
                liquidMode = LiquidMode.Clear,
                swipeBack = false,
                uiScalePercent = 110,
            ),
            reopened.settings.first(),
        )

        repo.setPaletteSource(PaletteSource.SYSTEM)
        repo.setUiScalePercent(-1)
        val systemChoice = reopened.settings.first()
        assertEquals(PaletteSource.SYSTEM, systemChoice.paletteSource)
        assertEquals(80, systemChoice.uiScalePercent)
        assertEquals(PaletteSeedPreset.GREEN, systemChoice.paletteSeedPreset)
    }
}
