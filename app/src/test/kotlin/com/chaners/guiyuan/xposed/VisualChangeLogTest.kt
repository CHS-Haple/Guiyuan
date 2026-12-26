package com.chaners.guiyuan.xposed

import android.app.Application
import android.os.Looper
import com.chaners.guiyuan.settings.VisualCfg
import com.chaners.guiyuan.settings.FontFamilyChoice
import com.chaners.guiyuan.settings.FontSelection
import com.chaners.guiyuan.settings.FontWeightMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

private const val WIFI_WEIGHT_SETTING = "wifiWeight"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class VisualChangeLogTest {
    private val initial = VisualCfg(wifiWeight = 400, combinedScale = 1f)
    private val events = mutableListOf<List<VisualAdjustment>>()
    private val log = VisualChangeLog { events.add(it) }

    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test
    fun continuousChangesWaitForIdleAndIgnoreDuplicateSnapshots() {
        log.record(initial, true)
        for (step in 1..122) {
            val next = initial.copy(wifiWeight = 400 + step)
            log.record(next, true)
            log.record(next, true)
            advance(68)
        }
        assertTrue(events.isEmpty())
        advance(350)
        assertEquals(listOf(VisualAdjustment(WIFI_WEIGHT_SETTING, 400, 522, 122)), events.single())
    }

    @Test
    fun fieldSwitchAndDiscreteChangesPreserveOrder() {
        log.record(initial, false)
        val weight = initial.copy(wifiWeight = 500)
        val scaled = weight.copy(combinedScale = 1.1f)
        log.record(weight, true)
        log.record(scaled, true)
        log.record(scaled.copy(dualSignal = true), true)
        log.record(initial, true)
        assertEquals(
            listOf(
                listOf(VisualAdjustment(WIFI_WEIGHT_SETTING, 400, 500)),
                listOf(VisualAdjustment("combinedScale", 1f, 1.1f)),
                listOf(VisualAdjustment("dualSignal", false, true)),
                listOf(VisualAdjustment("dualSignal", true, false), VisualAdjustment("combinedScale", 1.1f, 1f), VisualAdjustment(WIFI_WEIGHT_SETTING, 500, 400)),
            ),
            events,
        )
        advance(500)
        assertEquals(4, events.size)
    }

    @Test
    fun disablingAndRebindingDiscardOutstandingCallbacks() {
        log.record(initial, true)
        log.record(initial.copy(topOffsetY = 2f), true)
        log.cancelPending()
        log.record(initial, true)
        log.clear()
        log.record(initial.copy(dualSignal = true), true)
        advance(500)
        assertTrue(events.isEmpty())
    }

    @Test
    fun changingAnExistingColorIsContinuousButTurningItOffIsImmediate() {
        log.record(initial.copy(vpnNetworkColor = -1), true)
        log.record(initial.copy(vpnNetworkColor = -2), true)
        log.record(initial.copy(vpnNetworkColor = -3), true)
        log.record(initial, true)
        assertEquals(listOf(listOf(VisualAdjustment("vpnNetworkColor", -1, -3, 2)), listOf(VisualAdjustment("vpnNetworkColor", -3, null))), events)
    }

    @Test
    fun discreteFontUpdatesKeepEndpointsAndMultiChangeIsOneEvent() {
        log.record(initial, true)
        val sans = initial.copy(typography = FontSelection(FontFamilyChoice.SANS))
        log.record(sans, true)
        val changed = sans.copy(
            typography = FontSelection(FontFamilyChoice.SERIF, FontWeightMode.TYPEFACE),
            showChargingIcon = false,
        )
        log.record(changed, true)
        assertEquals(
            listOf(
                listOf(VisualAdjustment("fontFamily", FontFamilyChoice.SYSTEM, FontFamilyChoice.SANS)),
                listOf(
                    VisualAdjustment("showChargingIcon", true, false),
                    VisualAdjustment("fontFamily", FontFamilyChoice.SANS, FontFamilyChoice.SERIF),
                    VisualAdjustment("fontWeightMode", FontWeightMode.AUTO, FontWeightMode.TYPEFACE),
                ),
            ),
            events,
        )
    }

    @Test
    fun pickerMemoryDoesNotEmitAnAppearanceEvent() {
        log.record(initial, true)
        log.record(initial.copy(vpnNetworkLastColor = -1), true)
        advance(500)
        assertTrue(events.isEmpty())
    }
}
