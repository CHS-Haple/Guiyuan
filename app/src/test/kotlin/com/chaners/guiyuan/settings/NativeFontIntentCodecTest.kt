package com.chaners.guiyuan.settings

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Read and write the real Android broadcast extra formats. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class NativeFontIntentCodecTest {
    @Test
    fun variableFontReportRoundTripsWithItsObservedWeightAndFamily() {
        val report = NativeFontAxis.Report(
            state = NativeFontAxis.State.Variable(FontWeightAxis(200f, 400f, 800f)),
            method = FontWeightMode.VARIATION_SETTINGS,
            family = FontFamilyChoice.SYSTEM,
            nativeWeight = 420,
        )
        val intent = Intent()
        NativeFontReportCodec.putReport(intent, "battery_", report)
        assertEquals(report, NativeFontReportCodec.intentReport(intent, "battery_"))
        assertEquals(NativeFontAxis.Report(), NativeFontReportCodec.intentReport(intent, "wifi_standard_"))
    }

    @Test
    fun discreteFontReportKeepsItsNativeAcceptedChoices() {
        val report = NativeFontAxis.Report(
            state = NativeFontAxis.State.Discrete(listOf(300, 500, 700)),
            method = FontWeightMode.TYPEFACE,
            family = FontFamilyChoice.SANS,
            nativeWeight = 500,
        )
        val intent = Intent()
        NativeFontReportCodec.putReport(intent, "", report)
        assertEquals(report, NativeFontReportCodec.intentReport(intent, ""))
        assertEquals(listOf(300, 500, 700), intent.getIntArrayExtra("steps")?.toList())
    }

    @Test
    fun separateWifiAndBatteryReportsRemainIndependent() {
        val wifi = NativeFontAxis.Report(
            state = NativeFontAxis.State.Requested,
            method = FontWeightMode.TYPEFACE,
            family = FontFamilyChoice.SYSTEM,
            nativeWeight = 660,
        )
        val battery = NativeFontAxis.Report(
            state = NativeFontAxis.State.Unavailable,
            method = FontWeightMode.OVERRIDE,
        )
        val intent = Intent()
        NativeFontReportCodec.putReport(intent, "wifi_standard_", wifi)
        NativeFontReportCodec.putReport(intent, "battery_", battery)
        assertEquals(wifi, NativeFontReportCodec.intentReport(intent, "wifi_standard_"))
        assertEquals(battery, NativeFontReportCodec.intentReport(intent, "battery_"))
        assertEquals(NativeFontAxis.Report(), NativeFontReportCodec.intentReport(intent, ""))
    }

    @Test
    fun unrecognizedMethodAndWeightCannotCreateARequestedCapability() {
        val intent = Intent().apply {
            putExtra("observed", true)
            putExtra("requested", true)
            putExtra("method", "AUTO")
            putExtra("native_weight", 1001)
        }
        val report = NativeFontReportCodec.intentReport(intent, "")
        assertEquals(NativeFontAxis.State.Unavailable, report.state)
        assertNull(report.method)
        assertNull(report.nativeWeight)
    }
}
