package com.chaners.guiyuan.settings

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val BATTERY_REPORT_PREFIX = "battery_"
private const val WIFI_REPORT_PREFIX = "wifi_standard_"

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
        NativeFontReportCodec.putReport(intent, BATTERY_REPORT_PREFIX, report)
        assertEquals(report, NativeFontReportCodec.intentReport(intent, BATTERY_REPORT_PREFIX))
        assertEquals(NativeFontAxis.Report(), NativeFontReportCodec.intentReport(intent, WIFI_REPORT_PREFIX))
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
        NativeFontReportCodec.putReport(intent, WIFI_REPORT_PREFIX, wifi)
        NativeFontReportCodec.putReport(intent, BATTERY_REPORT_PREFIX, battery)
        assertEquals(wifi, NativeFontReportCodec.intentReport(intent, WIFI_REPORT_PREFIX))
        assertEquals(battery, NativeFontReportCodec.intentReport(intent, BATTERY_REPORT_PREFIX))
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
