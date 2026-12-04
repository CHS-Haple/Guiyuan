package com.chaners.guiyuan.settings

import org.junit.Assert.assertEquals
import org.junit.Test

private const val TYPEFACE_WIRE_VALUE = "TYPEFACE"

class NativeFontReportsTest {
    private val selection = FontSelection(FontFamilyChoice.SANS, FontWeightMode.TYPEFACE)
    private val snapshot = mapOf(
        "boot_count" to 7,
        "selection_mode" to TYPEFACE_WIRE_VALUE,
        "selection_family" to "SANS",
        "observed" to true,
        "steps" to "400,700",
        "method" to TYPEFACE_WIRE_VALUE,
        "family" to "SANS",
        "battery_observed" to true,
        "battery_min" to 200f,
        "battery_default" to 400f,
        "battery_max" to 800f,
        "battery_method" to TYPEFACE_WIRE_VALUE,
        "battery_family" to "SYSTEM",
    )

    @Test
    fun readsBothSurfacesFromOneMatchingSnapshot() {
        val reports = NativeFontAxis.readReports(snapshot, 7, selection)
        assertEquals(NativeFontAxis.Report(
            NativeFontAxis.State.Discrete(listOf(400, 700)),
            FontWeightMode.TYPEFACE, FontFamilyChoice.SANS,
        ), reports.mobile)
        assertEquals(NativeFontAxis.Report(
            NativeFontAxis.State.Variable(FontWeightAxis(200f, 400f, 800f)),
            FontWeightMode.TYPEFACE, FontFamilyChoice.SYSTEM,
        ), reports.battery)
    }

    @Test
    fun wifiUsesIndependentNativeBaselineAndCapability() {
        val legacy = NativeFontAxis.readReports(snapshot, 7, selection)
        assertEquals(NativeFontAxis.Report(), legacy.wifiStandard)
        val wifi = snapshot + mapOf(
            "wifi_standard_observed" to true,
            "wifi_standard_steps" to "400,700",
            "wifi_standard_method" to TYPEFACE_WIRE_VALUE,
            "wifi_standard_family" to "SYSTEM",
            "wifi_standard_native_weight" to 660,
        )
        val reports = NativeFontAxis.readReports(wifi, 7, selection)
        assertEquals(legacy.mobile, reports.mobile)
        assertEquals(legacy.battery, reports.battery)
        assertEquals(NativeFontAxis.Report(
            NativeFontAxis.State.Discrete(listOf(400, 700)),
            FontWeightMode.TYPEFACE, FontFamilyChoice.SYSTEM, 660,
        ), reports.wifiStandard)
    }

    @Test
    fun requestedDomainIsExplicitAndDoesNotChangeOtherSurface() {
        val values = snapshot - "steps" + ("requested" to true)
        val reports = NativeFontAxis.readReports(values, 7, selection)
        assertEquals(NativeFontAxis.State.Requested, reports.mobile.state)
        assertEquals(NativeFontAxis.State.Variable(FontWeightAxis(200f, 400f, 800f)), reports.battery.state)
        assertEquals(NativeFontAxis.State.Unavailable,
            NativeFontAxis.readReports(values + ("method" to "OVERRIDE"), 7, selection).mobile.state)
        assertEquals(NativeFontAxis.State.Unavailable,
            NativeFontAxis.readReports(values - "requested", 7, selection).mobile.state)
    }

    @Test
    fun rejectsStaleBootOrEitherSelectionMismatchForBothSurfaces() {
        val pending = NativeFontAxis.Reports()
        assertEquals(pending, NativeFontAxis.readReports(snapshot, 8, selection))
        assertEquals(pending, NativeFontAxis.readReports(snapshot, -1, selection))
        assertEquals(pending, NativeFontAxis.readReports(snapshot, 7, selection.copy(mode = FontWeightMode.AUTO)))
        assertEquals(pending, NativeFontAxis.readReports(snapshot, 7, selection.copy(family = FontFamilyChoice.SYSTEM)))
        assertEquals(pending, NativeFontAxis.readReports(emptyMap<String, Any>(), 7, selection))
    }
}
