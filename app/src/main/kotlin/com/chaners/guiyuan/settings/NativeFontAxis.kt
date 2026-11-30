package com.chaners.guiyuan.settings

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.provider.Settings
import java.lang.reflect.InvocationTargetException
import kotlinx.coroutines.flow.Flow

// Read-only verified capability, paired with the selection that produced it.
internal object NativeFontAxis {
    const val ACTION = "com.chaners.guiyuan.NATIVE_FONT_AXIS"
    const val SYSTEM_UI = "com.android.systemui"
    const val RECEIVER = "com.chaners.guiyuan.settings.NativeFontAxisReceiver"
    const val REQUEST_KEY = "native_font_axis_request"
    private const val PREFS = "native_font_axis"
    private const val BOOT = "boot_count"
    private const val SELECTION_MODE = "selection_mode"
    private const val SELECTION_FAMILY = "selection_family"

    internal sealed interface State {
        data object Pending : State
        data object Unavailable : State
        data class Variable(val axis: FontWeightAxis) : State
        data class Discrete(val weights: List<Int>) : State
    }

    internal data class Report(
        val state: State = State.Pending,
        val method: FontWeightMode? = null,
        val family: FontFamilyChoice? = null,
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

    fun observe(context: Context, selection: FontSelection): Flow<Report> =
        observe(context, selection, "")

    fun observeBattery(context: Context, selection: FontSelection): Flow<Report> =
        observe(context, selection, "battery_")

    private fun observe(context: Context, selection: FontSelection, prefix: String): Flow<Report> {
        val app = context.applicationContext
        val source = prefs(app)
        return observePreferenceChanges(
            preferences = source,
            matchesKey = { true },
            snapshot = { read(app, source, selection, prefix) },
        )
    }

    private fun read(
        context: Context,
        prefs: SharedPreferences,
        selection: FontSelection,
        prefix: String,
    ): Report = runCatching {
        val boot = bootCount(context)
        if (boot < 0 || prefs.getInt(BOOT, -1) != boot ||
            prefs.getString(SELECTION_MODE, null) != selection.mode.name ||
            prefs.getString(SELECTION_FAMILY, null) != selection.family.name
        ) {
            Report()
        } else {
            val observed = prefs.getBoolean(prefix + "observed", false)
            val axis = FontWeightAxis(
                prefs.getFloat(prefix + "min", Float.NaN),
                prefs.getFloat(prefix + "default", Float.NaN),
                prefs.getFloat(prefix + "max", Float.NaN),
            )
            val steps = prefs.getString(prefix + "steps", null)
                ?.split(',')?.mapNotNull(String::toIntOrNull).orEmpty()
            Report(
                state = NativeFontAxisPolicy.state(observed, axis, steps),
                method = actualMethod(prefs.getString(prefix + "method", null)),
                family = actualFamily(prefs.getString(prefix + "family", null)),
            )
        }
    }.onFailure(::rethrowFatal).getOrDefault(Report())

    fun putReports(intent: Intent, selection: FontSelection, mobile: Report, battery: Report): Intent =
        intent.putExtra(SELECTION_MODE, selection.mode.name)
            .putExtra(SELECTION_FAMILY, selection.family.name)
            .also {
                putReport(it, "", mobile)
                putReport(it, "battery_", battery)
            }

    private fun putReport(intent: Intent, prefix: String, report: Report) {
        intent.putExtra(prefix + "observed", report.state != State.Pending)
        intent.putExtra(prefix + "method", report.method?.name)
        intent.putExtra(prefix + "family", report.family?.name)
        when (val state = report.state) {
            is State.Variable -> intent.putExtra(prefix + "min", state.axis.min)
                .putExtra(prefix + "default", state.axis.default)
                .putExtra(prefix + "max", state.axis.max)
            is State.Discrete -> intent.putExtra(prefix + "steps", state.weights.toIntArray())
            else -> Unit
        }
    }

    private fun actualMethod(value: String?): FontWeightMode? =
        FontWeightMode.entries.firstOrNull { it != FontWeightMode.AUTO && it.name == value }

    private fun actualFamily(value: String?): FontFamilyChoice? =
        FontFamilyChoice.entries.firstOrNull { it.name == value }

    private fun intentReport(intent: Intent, prefix: String): Report {
        val axis = FontWeightAxis(
            intent.getFloatExtra(prefix + "min", Float.NaN),
            intent.getFloatExtra(prefix + "default", Float.NaN),
            intent.getFloatExtra(prefix + "max", Float.NaN),
        )
        val steps = intent.getIntArrayExtra(prefix + "steps")?.toList().orEmpty()
        val observed = intent.getBooleanExtra(prefix + "observed", false)
        return Report(
            state = NativeFontAxisPolicy.state(observed, axis, steps),
            method = actualMethod(intent.getStringExtra(prefix + "method")),
            family = actualFamily(intent.getStringExtra(prefix + "family")),
        )
    }

    private fun write(editor: SharedPreferences.Editor, prefix: String, report: Report) {
        editor.remove(prefix + "min").remove(prefix + "default").remove(prefix + "max")
            .remove(prefix + "steps")
            .putBoolean(prefix + "observed", report.state != State.Pending)
            .putString(prefix + "method", report.method?.name)
            .putString(prefix + "family", report.family?.name)
        when (val state = report.state) {
            is State.Variable -> editor.putFloat(prefix + "min", state.axis.min)
                .putFloat(prefix + "default", state.axis.default)
                .putFloat(prefix + "max", state.axis.max)
            is State.Discrete -> editor.putString(prefix + "steps", state.weights.joinToString(","))
            else -> Unit
        }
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
        write(editor, "", intentReport(intent, ""))
        write(editor, "battery_", intentReport(intent, "battery_"))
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
