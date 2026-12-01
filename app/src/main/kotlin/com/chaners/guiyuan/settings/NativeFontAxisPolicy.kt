package com.chaners.guiyuan.settings

// Pure sender and variable-font validation, separate from persisted report ownership.
internal object NativeFontAxisPolicy {
    internal fun state(
        reported: Boolean,
        axis: FontWeightAxis?,
        steps: List<Int> = emptyList(),
        requested: Boolean = false,
        method: FontWeightMode? = null,
    ): NativeFontAxis.State = when {
        !reported -> NativeFontAxis.State.Pending
        requested -> if (method == FontWeightMode.TYPEFACE) NativeFontAxis.State.Requested
            else NativeFontAxis.State.Unavailable
        steps.isNotEmpty() -> FontWeightSupport.discrete(steps)?.let { NativeFontAxis.State.Discrete(it.weights) }
            ?: NativeFontAxis.State.Unavailable
        else -> FontWeightSupport.continuous(axis)?.let { NativeFontAxis.State.Variable(it.axis) }
            ?: NativeFontAxis.State.Unavailable
    }

    internal fun isSystemUiSender(uid: Int, pkg: String?, installedUid: Int?): Boolean =
        uid >= 0 && pkg == NativeFontAxis.SYSTEM_UI && uid == installedUid

    fun checked(axis: FontWeightAxis?): FontWeightAxis? =
        axis?.takeIf {
            it.min.isFinite() && it.default.isFinite() && it.max.isFinite() &&
                it.min >= 1f && it.min <= it.default && it.default <= it.max &&
                it.max <= 1000f && it.min < it.max
        }
}
