package com.chaners.guiyuan.settings

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Real SharedPreferences writer and migration, not a second preferences implementation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class VisualRepoAndroidPrefsTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun clearVisualPreferences() {
        context.getSharedPreferences(VISUAL_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun layoutScopedOptionsRemainIndependentThroughRepositoryRecreation() {
        val repo = VisualRepo(context)
        repo.setLayout(ContentLayout.NETWORK_CENTER)
        repo.setTopChargingIconOnLeft(true)
        repo.setSingleRowDotArrangement(SignalDotArrangement.HORIZONTAL)

        repo.setLayout(ContentLayout.MOBILE_CENTER)
        assertFalse(repo.current().topChargingIconOnLeft)
        assertEquals(SignalDotArrangement.CURVED, repo.current().singleRowDotArrangement)
        repo.setTopChargingIconOnLeft(false)

        val reopened = VisualRepo(context)
        reopened.setLayout(ContentLayout.NETWORK_CENTER)
        assertTrue(reopened.current().topChargingIconOnLeft)
        assertEquals(SignalDotArrangement.HORIZONTAL, reopened.current().singleRowDotArrangement)
        reopened.setLayout(ContentLayout.MOBILE_CENTER)
        assertFalse(reopened.current().topChargingIconOnLeft)
    }

    @Test
    fun contentLayoutChoicesReadEverySavedProfileWithoutSelectingIt() {
        val repo = VisualRepo(context)
        val prefs = context.getSharedPreferences(VISUAL_PREFS_NAME, Context.MODE_PRIVATE)
        val scales = mapOf(
            ContentLayout.NETWORK_CENTER to 0.7f,
            ContentLayout.MOBILE_CENTER to 0.8f,
            ContentLayout.BATTERY_CENTER to 0.9f,
        )
        scales.forEach { (layout, scale) ->
            repo.setLayout(layout)
            repo.setCombinedScale(scale)
        }
        repo.setLayout(ContentLayout.MOBILE_CENTER)
        repo.setDualSignal(true)
        repo.setFontFamily(FontFamilyChoice.SANS)
        val before = prefs.all.toMap()

        val choices = repo.currentLayouts()

        assertEquals(ContentLayout.MOBILE_CENTER, choices.selected)
        assertEquals(repo.current(), choices.active)
        assertEquals(ContentLayout.entries.toSet(), choices.profiles.keys)
        choices.profiles.forEach { (layout, visual) ->
            assertEquals(layout, visual.layout)
            assertEquals(scales.getValue(layout), visual.combinedScale, 0f)
            assertTrue(visual.dualSignal)
            assertEquals(FontFamilyChoice.SANS, visual.typography.family)
        }
        assertEquals(before, prefs.all)

        repo.setLayout(ContentLayout.NETWORK_CENTER)
        assertEquals(
            before + (CONTENT_LAYOUT_KEY to ContentLayout.NETWORK_CENTER.persistedValue),
            prefs.all,
        )
        assertEquals(choices.profiles.getValue(ContentLayout.NETWORK_CENTER), repo.current())
    }

    @Test
    fun signalArrangementSelectionWritesOnlyTheCorrespondingRowInTheActiveLayout() {
        val repo = VisualRepo(context)
        val prefs = context.getSharedPreferences(VISUAL_PREFS_NAME, Context.MODE_PRIVATE)
        val layout = ContentLayout.BATTERY_CENTER
        repo.setLayout(layout)
        repo.setDualSignal(true)
        val before = prefs.all.toMap()

        repo.setSingleRowDotArrangement(SignalDotArrangement.HORIZONTAL)
        val single = before + (
            visualProfileKey(layout, SINGLE_ROW_DOT_STYLE_KEY) to SignalDotArrangement.HORIZONTAL.persistedValue
        )
        assertEquals(single, prefs.all)
        assertEquals(SignalDotArrangement.HORIZONTAL, repo.current().singleRowDotArrangement)

        repo.setDualRowDotArrangement(SignalDotArrangement.CURVED)
        assertEquals(
            single + (visualProfileKey(layout, DUAL_ROW_DOT_ARRANGEMENT_KEY) to SignalDotArrangement.CURVED.persistedValue),
            prefs.all,
        )
        assertEquals(SignalDotArrangement.CURVED, repo.current().dualRowDotArrangement)
        assertEquals(SignalDotArrangement.HORIZONTAL, repo.current().singleRowDotArrangement)
        assertEquals(ContentLayout.BATTERY_CENTER, repo.current().layout)
    }

    @Test
    fun fontAndWifiStandardPreferencesAreSharedAcrossContentLayouts() {
        val repo = VisualRepo(context)
        repo.setWifiStandardMode(WifiStandardMode.ALWAYS)
        repo.setWifiStandardWeight(780)
        repo.setFontFamily(FontFamilyChoice.SANS)
        repo.setFontWeightMode(FontWeightMode.TYPEFACE)
        repo.setLayout(ContentLayout.BATTERY_CENTER)
        val cfg = VisualRepo(context).current()
        assertEquals(ContentLayout.BATTERY_CENTER, cfg.layout)
        assertEquals(WifiStandardMode.ALWAYS, cfg.wifiStandardMode)
        assertEquals(780, cfg.wifiStandardWeight)
        assertEquals(FontSelection(FontFamilyChoice.SANS, FontWeightMode.TYPEFACE), cfg.typography)
    }

    @Test
    fun invalidControlValuesAreNormalizedAtThePersistedWriter() {
        val repo = VisualRepo(context)
        repo.setWifiStandardWeight(-100)
        assertEquals(0, repo.current().wifiStandardWeight)
        repo.setWifiStandardWeight(3000)
        assertEquals(1000, repo.current().wifiStandardWeight)
        repo.setWifiStandardScale(Float.NaN)
        assertEquals(WIFI_STANDARD_SCALE_DEFAULT, repo.current().wifiStandardScale, 0.001f)
        repo.setTopTextWeight(Int.MAX_VALUE)
        assertEquals(BATTERY_TOP_TEXT_WEIGHT_MAX, repo.current().topTextWeight)
    }

    @Test
    fun singleRowGeometryCannotAdoptTheDualOnlyLayout() {
        val repo = VisualRepo(context)
        repo.setDualSignal(true)
        repo.setDualRowDotArrangement(SignalDotArrangement.HORIZONTAL)
        assertTrue(repo.current().dualSignal)
        assertEquals(SignalDotArrangement.HORIZONTAL, repo.current().dualRowDotArrangement)
        assertThrows(IllegalArgumentException::class.java) {
            repo.setSingleRowDotArrangement(SignalDotArrangement.BOTH_SIDES)
        }
        assertEquals(SignalDotArrangement.CURVED, repo.current().singleRowDotArrangement)
    }

    @Test
    fun turningReadoutOffAndBackOnKeepsItsExplicitOffset() {
        val repo = VisualRepo(context)
        repo.setLayout(ContentLayout.BATTERY_CENTER)
        repo.setTopReadout(true)
        repo.setTopOffsetY(3f)
        val configured = repo.current().topOffsetY
        repo.setTopReadout(false)
        assertFalse(repo.current().showTopReadout)
        repo.setTopReadout(true)
        assertTrue(repo.current().showTopReadout)
        assertEquals(configured, repo.current().topOffsetY, 0.001f)
    }

    @Test
    fun savedSnapshotRollsBackAnUnwantedLayoutChange() {
        val repo = VisualRepo(context)
        repo.setLayout(ContentLayout.MOBILE_CENTER)
        repo.setTopChargingIconOnLeft(true)
        val before = repo.backupSnapshot()
        repo.setLayout(ContentLayout.BATTERY_CENTER)
        repo.setTopChargingIconOnLeft(false)
        assertTrue(repo.rollbackBackup(before))
        val restored = repo.current()
        assertEquals(ContentLayout.MOBILE_CENTER, restored.layout)
        assertTrue(restored.topChargingIconOnLeft)
    }
}
