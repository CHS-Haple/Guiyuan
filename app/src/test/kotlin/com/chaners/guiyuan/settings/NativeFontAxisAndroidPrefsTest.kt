package com.chaners.guiyuan.settings

import android.app.Application
import android.content.Context
import android.content.Intent
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A broadcast report is committed to one boot/selection-scoped Android preference bank. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = Application::class)
class NativeFontAxisAndroidPrefsTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("native_font_axis", Context.MODE_PRIVATE)
    private val selection = FontSelection(FontFamilyChoice.SANS, FontWeightMode.TYPEFACE)

    @Before
    fun reset() {
        prefs.edit().clear().commit()
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 123)
    }

    @Test
    fun validReportPersistsAllThreeIndependentNativeFontSurfaces() {
        val mobile = NativeFontAxis.Report(
            NativeFontAxis.State.Discrete(listOf(400, 700)),
            FontWeightMode.TYPEFACE, FontFamilyChoice.SANS, 400,
        )
        val battery = NativeFontAxis.Report(
            NativeFontAxis.State.Variable(FontWeightAxis(200f, 400f, 800f)),
            FontWeightMode.VARIATION_SETTINGS, FontFamilyChoice.SYSTEM, 400,
        )
        val wifi = NativeFontAxis.Report(
            NativeFontAxis.State.Requested,
            FontWeightMode.TYPEFACE, FontFamilyChoice.SYSTEM, 660,
        )
        val intent = NativeFontAxis.putReports(Intent(), selection, mobile, battery, wifi)
        NativeFontAxis.save(context, intent)
        assertEquals(
            NativeFontAxis.Reports(mobile, battery, wifi),
            NativeFontAxis.readReports(prefs.all, 123, selection),
        )
        assertEquals(
            NativeFontAxis.Reports(),
            NativeFontAxis.readReports(prefs.all, 124, selection),
        )
    }

    @Test
    fun malformedSenderSelectionNeverPublishesAnObservedReport() {
        val invalid = Intent().apply {
            putExtra("selection_mode", "not_a_font_mode")
            putExtra("selection_family", "SANS")
        }
        NativeFontAxis.save(context, invalid)
        assertTrue(prefs.all.isEmpty())
    }

    @Test
    fun unknownBootClearsOldNativeReportInsteadOfReusingIt() {
        val report = NativeFontAxis.Report(
            NativeFontAxis.State.Requested,
            FontWeightMode.TYPEFACE, FontFamilyChoice.SYSTEM, 600,
        )
        val intent = NativeFontAxis.putReports(Intent(), selection, report, report)
        NativeFontAxis.save(context, intent)
        assertTrue(prefs.all.isNotEmpty())
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        NativeFontAxis.save(context, intent)
        assertTrue(prefs.all.isEmpty())
    }
}
