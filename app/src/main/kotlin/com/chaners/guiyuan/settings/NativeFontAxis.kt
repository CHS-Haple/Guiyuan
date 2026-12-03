package com.chaners.guiyuan.settings

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.provider.Settings
import com.chaners.guiyuan.settings.NativeFontReportCodec.actualFamily
import com.chaners.guiyuan.settings.NativeFontReportCodec.intentReport
import com.chaners.guiyuan.settings.NativeFontReportCodec.putReport
import com.chaners.guiyuan.settings.NativeFontReportCodec.readReport
import com.chaners.guiyuan.settings.NativeFontReportCodec.writeReport
import java.lang.reflect.InvocationTargetException
import kotlinx.coroutines.flow.Flow

// Read-only adjustment domain, paired with the selection that produced it.
internal object NativeFontAxis {
    const val ACTION = "com.chaners.guiyuan.NATIVE_FONT_AXIS"
    const val SYSTEM_UI = "com.android.systemui"
    const val RECEIVER = "com.chaners.guiyuan.settings.NativeFontAxisReceiver"
    const val REQUEST_KEY = "native_font_axis_request"
    private const val PREFS = "native_font_axis"
    private const val BOOT = "boot_count"
    private const val SELECTION_MODE = "selection_mode"
    private const val SELECTION_FAMILY = "selection_family"
    private const val BATTERY_PREFIX = "battery_"
    private const val WIFI_PREFIX = "wifi_standard_"
    internal sealed interface State {
        data object Pending : State
        data object Unavailable : State
        data object Requested : State
        data class Variable(val axis: FontWeightAxis) : State
        data class Discrete(val weights: List<Int>) : State
    }

    internal data class Report(
        val state: State = State.Pending,
        val method: FontWeightMode? = null,
        val family: FontFamilyChoice? = null,
        val nativeWeight: Int? = null,
    )

    internal data class Reports(
        val mobile: Report = Report(),
        val battery: Report = Report(),
        val wifiStandard: Report = Report(),
    )

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    internal fun rethrowFatal(error: Throwable) {
        val cause = (error as? InvocationTargetException)?.targetException ?: error
        if (cause is VirtualMachineError || cause is ThreadDeath) throw cause
    }

    private fun bootCount(context: Context): Int =
        runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        }.onFailure(::rethrowFatal).getOrDefault(-1)

    fun observe(context: Context, selection: FontSelection): Flow<Reports> {
        val app = context.applicationContext
        val source = prefs(app)
        return observePreferenceChanges(
            preferences = source,
            matchesKey = { true },
            snapshot = {
                runCatching { readReports(source.all, bootCount(app), selection) }
                    .onFailure(::rethrowFatal).getOrDefault(Reports())
            },
        )
    }

    // Both capabilities and their selection identity come from one preference snapshot.
    internal fun readReports(values: Map<String, *>, boot: Int, selection: FontSelection): Reports {
        if (boot < 0 || values[BOOT] != boot ||
            values[SELECTION_MODE] != selection.mode.name ||
            values[SELECTION_FAMILY] != selection.family.name
        ) return Reports()
        return Reports(readReport(values, ""), readReport(values, BATTERY_PREFIX), readReport(values, WIFI_PREFIX))
    }

    fun putReports(
        intent: Intent, selection: FontSelection, mobile: Report, battery: Report,
        wifiStandard: Report = Report(),
    ): Intent =
        intent.putExtra(SELECTION_MODE, selection.mode.name)
            .putExtra(SELECTION_FAMILY, selection.family.name)
            .also {
                putReport(it, "", mobile)
                putReport(it, BATTERY_PREFIX, battery)
                putReport(it, WIFI_PREFIX, wifiStandard)
            }

    fun save(context: Context, intent: Intent) {
        val boot = bootCount(context)
        val mode = FontWeightMode.entries.firstOrNull { it.name == intent.getStringExtra(SELECTION_MODE) } ?: return
        val family = actualFamily(intent.getStringExtra(SELECTION_FAMILY)) ?: return
        val editor = prefs(context).edit()
        if (boot < 0) {
            editor.clear().apply()
            return
        }
        editor.putInt(BOOT, boot).putString(SELECTION_MODE, mode.name).putString(SELECTION_FAMILY, family.name)
        writeReport(editor, "", intentReport(intent, ""))
        writeReport(editor, BATTERY_PREFIX, intentReport(intent, BATTERY_PREFIX))
        writeReport(editor, WIFI_PREFIX, intentReport(intent, WIFI_PREFIX))
        editor.apply()
    }
}

class NativeFontAxisReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != NativeFontAxis.ACTION) return
        val systemUiUid = runCatching {
            context.packageManager.getPackageUid(NativeFontAxis.SYSTEM_UI, 0)
        }.onFailure(NativeFontAxis::rethrowFatal).getOrNull()
        if (!NativeFontAxisPolicy.isSystemUiSender(sentFromUid, sentFromPackage, systemUiUid)) return
        NativeFontAxis.save(context, intent)
    }
}
