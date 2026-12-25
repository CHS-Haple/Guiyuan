package com.chaners.guiyuan.settings

import android.content.Intent
import android.content.SharedPreferences
import com.chaners.guiyuan.settings.NativeFontAxis.Report
import com.chaners.guiyuan.settings.NativeFontAxis.State

// Shared report fields for the broadcast and preference formats; no persistence ownership.
internal object NativeFontReportCodec {
    private const val OBSERVED = "observed"
    private const val REQUESTED = "requested"
    private const val METHOD = "method"
    private const val FAMILY = "family"
    private const val MIN = "min"
    private const val DEFAULT = "default"
    private const val MAX = "max"
    private const val STEPS = "steps"
    private const val NATIVE_WEIGHT = "native_weight"

    fun readReport(values: Map<String, *>, prefix: String): Report {
        val observed = values[prefix + OBSERVED] as? Boolean ?: false
        val axis = FontWeightAxis(
            values[prefix + MIN] as? Float ?: Float.NaN,
            values[prefix + DEFAULT] as? Float ?: Float.NaN,
            values[prefix + MAX] as? Float ?: Float.NaN,
        )
        // An invalid entry invalidates the whole reported domain; partial parsing
        // would turn corrupted evidence into a different set of usable weights.
        val stepKey = prefix + STEPS
        val encodedSteps = (values[stepKey] as? String)?.split(',')
        val parsedSteps = encodedSteps?.mapNotNull(String::toIntOrNull).orEmpty()
        val malformedSteps = values.containsKey(stepKey) && encodedSteps?.size != parsedSteps.size
        val steps = parsedSteps.takeUnless { malformedSteps }.orEmpty()
        val method = actualMethod(values[prefix + METHOD] as? String)
        return Report(
            state = NativeFontAxisPolicy.state(
                observed, axis.takeUnless { malformedSteps }, steps,
                values[prefix + REQUESTED] == true, method,
            ),
            method = method,
            family = actualFamily(values[prefix + FAMILY] as? String),
            nativeWeight = (values[prefix + NATIVE_WEIGHT] as? Int)?.takeIf { it in 1..1000 },
        )
    }

    fun putReport(intent: Intent, prefix: String, report: Report) {
        intent.putExtra(prefix + OBSERVED, report.state != State.Pending)
        intent.putExtra(prefix + REQUESTED, report.state == State.Requested)
        intent.putExtra(prefix + METHOD, report.method?.name)
        intent.putExtra(prefix + FAMILY, report.family?.name)
        intent.putExtra(prefix + NATIVE_WEIGHT, report.nativeWeight ?: 0)
        when (val state = report.state) {
            is State.Variable -> intent.putExtra(prefix + MIN, state.axis.min)
                .putExtra(prefix + DEFAULT, state.axis.default)
                .putExtra(prefix + MAX, state.axis.max)
            is State.Discrete -> intent.putExtra(prefix + STEPS, state.weights.toIntArray())
            else -> Unit
        }
    }

    private fun actualMethod(value: String?): FontWeightMode? =
        FontWeightMode.entries.firstOrNull { it != FontWeightMode.AUTO && it.name == value }

    fun actualFamily(value: String?): FontFamilyChoice? =
        FontFamilyChoice.entries.firstOrNull { it.name == value }

    fun intentReport(intent: Intent, prefix: String): Report {
        val axis = FontWeightAxis(
            intent.getFloatExtra(prefix + MIN, Float.NaN),
            intent.getFloatExtra(prefix + DEFAULT, Float.NaN),
            intent.getFloatExtra(prefix + MAX, Float.NaN),
        )
        val steps = intent.getIntArrayExtra(prefix + STEPS)?.toList().orEmpty()
        val observed = intent.getBooleanExtra(prefix + OBSERVED, false)
        val method = actualMethod(intent.getStringExtra(prefix + METHOD))
        return Report(
            state = NativeFontAxisPolicy.state(
                observed, axis, steps, intent.getBooleanExtra(prefix + REQUESTED, false), method,
            ),
            method = method,
            family = actualFamily(intent.getStringExtra(prefix + FAMILY)),
            nativeWeight = intent.getIntExtra(prefix + NATIVE_WEIGHT, 0).takeIf { it in 1..1000 },
        )
    }

    fun writeReport(editor: SharedPreferences.Editor, prefix: String, report: Report) {
        editor.remove(prefix + MIN).remove(prefix + DEFAULT).remove(prefix + MAX)
            .remove(prefix + STEPS)
            .putBoolean(prefix + OBSERVED, report.state != State.Pending)
            .putBoolean(prefix + REQUESTED, report.state == State.Requested)
            .putString(prefix + METHOD, report.method?.name)
            .putString(prefix + FAMILY, report.family?.name)
            .putInt(prefix + NATIVE_WEIGHT, report.nativeWeight ?: 0)
        when (val state = report.state) {
            is State.Variable -> editor.putFloat(prefix + MIN, state.axis.min)
                .putFloat(prefix + DEFAULT, state.axis.default)
                .putFloat(prefix + MAX, state.axis.max)
            is State.Discrete -> editor.putString(prefix + STEPS, state.weights.joinToString(","))
            else -> Unit
        }
    }
}
