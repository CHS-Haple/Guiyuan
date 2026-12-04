package com.chaners.guiyuan.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

private const val TYPEFACE_WIRE_VALUE = "TYPEFACE"
private const val STEPS_WIRE_VALUE = "400,700"
private const val STEPS_FIELD = "steps"
private const val METHOD_FIELD = "method"
private const val REPORT_OBSERVED_FIELD = "observed"
private const val REPORT_NATIVE_WEIGHT_FIELD = "native_weight"
private const val WIFI_STANDARD_REPORT_PREFIX = "wifi_standard_"

class NativeFontReportsTest {
    private val selection = FontSelection(FontFamilyChoice.SANS, FontWeightMode.TYPEFACE)
    private val snapshot = mapOf(
        "boot_count" to 7,
        "selection_mode" to TYPEFACE_WIRE_VALUE,
        "selection_family" to "SANS",
        REPORT_OBSERVED_FIELD to true,
        STEPS_FIELD to STEPS_WIRE_VALUE,
        METHOD_FIELD to TYPEFACE_WIRE_VALUE,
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
            "wifi_standard_steps" to STEPS_WIRE_VALUE,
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
        val values = snapshot - STEPS_FIELD + ("requested" to true)
        val reports = NativeFontAxis.readReports(values, 7, selection)
        assertEquals(NativeFontAxis.State.Requested, reports.mobile.state)
        assertEquals(NativeFontAxis.State.Variable(FontWeightAxis(200f, 400f, 800f)), reports.battery.state)
        assertEquals(NativeFontAxis.State.Unavailable,
            NativeFontAxis.readReports(values + (METHOD_FIELD to "OVERRIDE"), 7, selection).mobile.state)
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

    @Test
    fun persistedWifiReportReplacesOldCapabilityWithoutChangingOtherSurface() {
        val prefs = VisualTestPreferences()
        val prefix = WIFI_STANDARD_REPORT_PREFIX
        val variable = NativeFontAxis.Report(
            NativeFontAxis.State.Variable(FontWeightAxis(200f, 400f, 800f)),
            FontWeightMode.TYPEFACE, FontFamilyChoice.SYSTEM, 400,
        )
        val discrete = NativeFontAxis.Report(
            NativeFontAxis.State.Discrete(listOf(400, 700)),
            FontWeightMode.TYPEFACE, FontFamilyChoice.SYSTEM, 700,
        )
        val mobile = NativeFontAxis.Report(
            NativeFontAxis.State.Discrete(listOf(400, 700)),
            FontWeightMode.TYPEFACE, FontFamilyChoice.SANS, 400,
        )
        val editor = prefs.edit()
        NativeFontReportCodec.writeReport(editor, "", mobile)
        NativeFontReportCodec.writeReport(editor, prefix, variable)
        editor.apply()
        assertEquals(variable, NativeFontReportCodec.readReport(prefs.all, prefix))

        val next = prefs.edit()
        NativeFontReportCodec.writeReport(next, prefix, discrete)
        next.apply()
        assertEquals(discrete, NativeFontReportCodec.readReport(prefs.all, prefix))
        for (field in listOf("min", "default", "max")) {
            assertFalse(prefs.contains(prefix + field))
        }

        val reset = prefs.edit()
        NativeFontReportCodec.writeReport(reset, prefix, NativeFontAxis.Report())
        reset.apply()
        assertEquals(NativeFontAxis.Report(), NativeFontReportCodec.readReport(prefs.all, prefix))
        assertFalse(prefs.contains(prefix + STEPS_FIELD))
        assertEquals(mobile, NativeFontReportCodec.readReport(prefs.all, ""))
    }

    @Test
    fun persistedReportDoesNotTreatInvalidNativeWeightAsObservedWeight() {
        val valid = mapOf(REPORT_OBSERVED_FIELD to true, STEPS_FIELD to STEPS_WIRE_VALUE, METHOD_FIELD to TYPEFACE_WIRE_VALUE)
        for (invalid in listOf(0, -1, 1001, "400")) {
            assertEquals(null, NativeFontReportCodec.readReport(valid + (REPORT_NATIVE_WEIGHT_FIELD to invalid), "").nativeWeight)
        }
        for (boundary in listOf(1, 1000)) {
            assertEquals(boundary, NativeFontReportCodec.readReport(valid + (REPORT_NATIVE_WEIGHT_FIELD to boundary), "").nativeWeight)
        }
    }

    @Test
    fun malformedWifiReportDoesNotBorrowAnotherSurfacesCapability() {
        val prefix = WIFI_STANDARD_REPORT_PREFIX
        val invalid = snapshot + mapOf(
            prefix + REPORT_OBSERVED_FIELD to true,
            prefix + METHOD_FIELD to "AUTO",
            prefix + "family" to "unknown",
            prefix + "min" to "200",
            prefix + "default" to 400f,
            prefix + "max" to 800f,
            prefix + REPORT_NATIVE_WEIGHT_FIELD to "400",
        )
        val reports = NativeFontAxis.readReports(invalid, 7, selection)
        val original = NativeFontAxis.readReports(snapshot, 7, selection)
        assertEquals(original.mobile, reports.mobile)
        assertEquals(original.battery, reports.battery)
        assertEquals(NativeFontAxis.Report(NativeFontAxis.State.Unavailable), reports.wifiStandard)
    }

    @Test
    fun persistedRequestedReportClearsPreviousDiscreteDomain() {
        val prefs = VisualTestPreferences()
        val prefix = WIFI_STANDARD_REPORT_PREFIX
        val discrete = NativeFontAxis.Report(
            NativeFontAxis.State.Discrete(listOf(400, 700)),
            FontWeightMode.TYPEFACE, FontFamilyChoice.SYSTEM, 400,
        )
        val requested = NativeFontAxis.Report(
            NativeFontAxis.State.Requested,
            FontWeightMode.TYPEFACE, FontFamilyChoice.SYSTEM, 500,
        )
        val initial = prefs.edit()
        NativeFontReportCodec.writeReport(initial, "", discrete)
        NativeFontReportCodec.writeReport(initial, prefix, discrete)
        initial.apply()
        val editor = prefs.edit()
        NativeFontReportCodec.writeReport(editor, prefix, requested)
        editor.apply()
        assertEquals(requested, NativeFontReportCodec.readReport(prefs.all, prefix))
        assertFalse(prefs.contains(prefix + STEPS_FIELD))
        assertEquals(discrete, NativeFontReportCodec.readReport(prefs.all, ""))
    }

    @Test
    fun malformedDiscreteWireDomainFailsClosedInsteadOfPartiallyParsing() {
        val valid = mapOf(REPORT_OBSERVED_FIELD to true, STEPS_FIELD to STEPS_WIRE_VALUE, METHOD_FIELD to TYPEFACE_WIRE_VALUE)
        val expected = NativeFontAxis.State.Discrete(listOf(400, 700))
        assertEquals(expected, NativeFontReportCodec.readReport(valid, "").state)
        for (encoded in listOf("400,broken,700", "400,,700", "400,700,", "400,2147483648,700")) {
            assertEquals(
                "malformed steps: $encoded",
                NativeFontAxis.State.Unavailable,
                NativeFontReportCodec.readReport(valid + (STEPS_FIELD to encoded), "").state,
            )
        }
    }

    @Test
    fun invalidDiscreteWireDomainDoesNotLeakAcrossFontSurfaces() {
        val values = snapshot + mapOf(
            "wifi_standard_observed" to true,
            "wifi_standard_steps" to "400,oops,700",
            "wifi_standard_method" to TYPEFACE_WIRE_VALUE,
        )
        val previous = NativeFontAxis.readReports(snapshot, 7, selection)
        val current = NativeFontAxis.readReports(values, 7, selection)
        assertEquals(previous.mobile, current.mobile)
        assertEquals(previous.battery, current.battery)
        assertEquals(NativeFontAxis.State.Unavailable, current.wifiStandard.state)
    }

    @Test
    fun damagedDiscreteDomainCannotFallBackToAnUnrelatedStaleAxis() {
        val base = mapOf(
            REPORT_OBSERVED_FIELD to true,
            METHOD_FIELD to TYPEFACE_WIRE_VALUE,
            "min" to 200f, "default" to 400f, "max" to 800f,
        )
        assertEquals(
            NativeFontAxis.State.Variable(FontWeightAxis(200f, 400f, 800f)),
            NativeFontReportCodec.readReport(base, "").state,
        )
        for (corrupt in listOf("400,broken,700", "400,,700", "", null)) {
            val damaged = base + (STEPS_FIELD to corrupt)
            assertEquals(NativeFontAxis.State.Unavailable, NativeFontReportCodec.readReport(damaged, "").state)
            assertEquals(
                NativeFontAxis.State.Pending,
                NativeFontReportCodec.readReport(damaged + (REPORT_OBSERVED_FIELD to false), "").state,
            )
        }
        val requested = base + mapOf(STEPS_FIELD to "400,broken", "requested" to true)
        assertEquals(
            NativeFontAxis.State.Requested,
            NativeFontReportCodec.readReport(requested, "").state,
        )
    }
}
