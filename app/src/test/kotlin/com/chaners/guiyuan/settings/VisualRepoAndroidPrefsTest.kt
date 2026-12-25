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
        context.getSharedPreferences(COMBINED_STATUS_VISUAL_PREFS_NAME, Context.MODE_PRIVATE)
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
        assertEquals(WIFI_STANDARD_SIZE_SCALE_DEFAULT, repo.current().wifiStandardScale, 0.001f)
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
