package com.chaners.guiyuan.ui.screens

import android.app.Application
import android.content.Context
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.mutableStateOf
import com.chaners.guiyuan.settings.ContentLayout
import com.chaners.guiyuan.settings.FEATURE_PREFS
import com.chaners.guiyuan.settings.FeatureRepo
import com.chaners.guiyuan.settings.SignalDotArrangement
import com.chaners.guiyuan.settings.VISUAL_PREFS_NAME
import com.chaners.guiyuan.settings.VisualRepo
import com.chaners.guiyuan.settings.WifiStandardMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class FeatureNumberTest {
    @Test
    fun everyNumberUsesItsOwnRealPreferenceWriter() {
        assertEquals(20, FeatureNumber.entries.map { it.titleRes }.distinct().size)
        FeatureNumber.entries.forEach { target ->
            val data = settingsFor(target)
            val spec = target.bind(data)
            assertTrue(target.name, spec.enabled)
            val range = spec.range
            val oldValue = range.displayValue(spec.value)
            val newValue = if (oldValue == range.displayRange.first) range.displayRange.last else range.displayRange.first
            val editor = newEditor()
            editor.open(target, spec, data.visual)
            editor.confirm(target, data, newValue)
            val saved = target.bind(refresh(data))
            assertEquals(target.name, newValue, saved.range.displayValue(saved.value))
        }
    }

    @Test
    fun profileChangeDoesNotWriteToTheNewProfile() {
        val target = FeatureNumber.COMBINED_SIZE
        val data = settingsFor(target)
        val spec = target.bind(data)
        val editor = newEditor()
        editor.open(target, spec, data.visual)
        data.visualRepo.setLayout(ContentLayout.BATTERY_CENTER)
        val changed = refresh(data)
        val before = changed.visual.combinedScale
        assertFalse(editor.owns(target, changed.visual))
        editor.confirm(target, data, spec.range.displayRange.first)
        assertEquals(before, data.visualRepo.current().combinedScale, 0f)
    }

    @Test
    fun disabledChildDoesNotCommitADraft() {
        val target = FeatureNumber.WIFI_STANDARD_SIZE
        val data = settingsFor(target)
        val spec = target.bind(data)
        val editor = newEditor()
        editor.open(target, spec, data.visual)
        data.visualRepo.setWifiStandardMode(WifiStandardMode.OFF)
        val before = data.visualRepo.current().wifiStandardScale
        editor.confirm(target, data, spec.range.displayRange.first)
        assertEquals(before, data.visualRepo.current().wifiStandardScale, 0f)
    }

    @Test
    fun globalSettingsWriteTheirIndependentRepositoryFields() {
        val data = settingsFor(FeatureNumber.LOW_BATTERY)
        val editor = newEditor()
        val threshold = FeatureNumber.LOW_BATTERY
        val thresholdSpec = threshold.bind(data)
        editor.open(threshold, thresholdSpec, data.visual)
        val newThreshold = thresholdSpec.range.displayRange.first
        editor.confirm(threshold, data, newThreshold)
        assertEquals(newThreshold, data.featureRepo.current().lowBatteryThreshold)

        editor.input.dismiss()
        val wifi = FeatureNumber.WIFI_STANDARD_SIZE
        val wifiSpec = wifi.bind(refresh(data))
        editor.open(wifi, wifiSpec, data.visual)
        data.visualRepo.setLayout(ContentLayout.BATTERY_CENTER)
        val newScale = wifiSpec.range.displayRange.first
        editor.confirm(wifi, data, newScale)
        assertEquals(wifiSpec.range.unit.raw(newScale), data.visualRepo.current().wifiStandardScale, 0.001f)
    }

    @Test
    fun openingAnotherTargetDoesNotReplaceAnActiveSession() {
        val first = FeatureNumber.COMBINED_SIZE
        val second = FeatureNumber.OUTER_WEIGHT
        val data = settingsFor(first)
        val editor = newEditor()
        val firstSpec = first.bind(data)
        editor.open(first, firstSpec, data.visual)
        editor.open(second, second.bind(data), data.visual)
        assertEquals(first, editor.target)
        assertEquals(firstSpec.range.displayValue(firstSpec.value).toString(), editor.input.draft.text.toString())
    }

    private fun settingsFor(target: FeatureNumber): FeatureSettingsData {
        val context: Context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(VISUAL_PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(FEATURE_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        val feature = FeatureRepo(context)
        val visual = VisualRepo(context)
        feature.setEnabled(true)
        visual.setLayout(
            when (target) {
                FeatureNumber.WIFI_OFFSET, FeatureNumber.MOBILE_OFFSET -> ContentLayout.BATTERY_CENTER
                FeatureNumber.MOBILE_BOTTOM_OFFSET -> ContentLayout.MOBILE_CENTER
                else -> ContentLayout.NETWORK_CENTER
            },
        )
        if (target in setOf(
                FeatureNumber.BOTH_SIDES_ACTIVITY_SIZE, FeatureNumber.BOTH_SIDES_ACTIVITY_OFFSET,
                FeatureNumber.BOTH_SIDES_CHARGING_OFFSET,
            )
        ) {
            visual.setDualSignal(true)
            visual.setDualRowDotArrangement(SignalDotArrangement.BOTH_SIDES)
        }
        visual.setBothSidesShowActivity(true)
        visual.setBothSidesBottomCharging(true)
        visual.setChargingIcon(true)
        visual.setTopReadout(true)
        visual.setWifiStandardMode(WifiStandardMode.ALWAYS)
        return FeatureSettingsData(feature, feature.current(), visual, visual.current())
    }

    private fun refresh(data: FeatureSettingsData) =
        data.copy(feature = data.featureRepo.current(), visual = data.visualRepo.current())

    private fun newEditor() = FeatureNumberEditor(
        IntegerEditor(TextFieldState(), mutableStateOf(false)), mutableStateOf(null), mutableStateOf(null),
    )
}
