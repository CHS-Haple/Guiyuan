package com.chaners.guiyuan.settings

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.provider.Settings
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
    )

    internal data class Reports(
        val mobile: Report = Report(),
        val battery: Report = Report(),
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
        return Reports(readReport(values, ""), readReport(values, "battery_"))
    }

    private fun readReport(values: Map<String, *>, prefix: String): Report {
        val observed = values[prefix + "observed"] as? Boolean ?: false
        val axis = FontWeightAxis(
            values[prefix + "min"] as? Float ?: Float.NaN,
            values[prefix + "default"] as? Float ?: Float.NaN,
            values[prefix + "max"] as? Float ?: Float.NaN,
        )
        val steps = (values[prefix + "steps"] as? String)?.split(',')?.mapNotNull(String::toIntOrNull).orEmpty()
        val method = actualMethod(values[prefix + "method"] as? String)
        return Report(
            state = NativeFontAxisPolicy.state(
                observed, axis, steps, values[prefix + "requested"] == true, method,
            ),
            method = method,
            family = actualFamily(values[prefix + "family"] as? String),
        )
    }

    fun putReports(intent: Intent, selection: FontSelection, mobile: Report, battery: Report): Intent =
        intent.putExtra(SELECTION_MODE, selection.mode.name)
            .putExtra(SELECTION_FAMILY, selection.family.name)
            .also {
                putReport(it, "", mobile)
                putReport(it, "battery_", battery)
            }

    private fun putReport(intent: Intent, prefix: String, report: Report) {
        intent.putExtra(prefix + "observed", report.state != State.Pending)
        intent.putExtra(prefix + "requested", report.state == State.Requested)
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
        val method = actualMethod(intent.getStringExtra(prefix + "method"))
        return Report(
            state = NativeFontAxisPolicy.state(
                observed, axis, steps, intent.getBooleanExtra(prefix + "requested", false), method,
            ),
            method = method,
            family = actualFamily(intent.getStringExtra(prefix + "family")),
        )
    }

    private fun write(editor: SharedPreferences.Editor, prefix: String, report: Report) {
        editor.remove(prefix + "min").remove(prefix + "default").remove(prefix + "max")
            .remove(prefix + "steps")
            .putBoolean(prefix + "observed", report.state != State.Pending)
            .putBoolean(prefix + "requested", report.state == State.Requested)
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
