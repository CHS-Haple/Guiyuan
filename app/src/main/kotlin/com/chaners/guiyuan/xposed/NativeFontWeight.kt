package com.chaners.guiyuan.xposed

import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import com.chaners.guiyuan.settings.FontWeightSupport
import com.chaners.guiyuan.settings.FontWeightMode
import com.chaners.guiyuan.settings.FontFamilyChoice
import com.chaners.guiyuan.settings.NativeFontAxis

internal enum class NativeWeightMethod {
    OVERRIDE,
    VARIATION_SETTINGS,
    TYPEFACE;

    fun apply(paint: Paint, weight: Int): Boolean {
        return when (this) {
            OVERRIDE -> {
                paint.setFontVariationOverride("'wght' $weight")
                true
            }
            VARIATION_SETTINGS -> paint.setFontVariationSettings("'wght' $weight")
            TYPEFACE -> {
                val source = paint.typeface ?: return false
                paint.typeface = Typeface.create(source, weight, source.isItalic)
                true
            }
        }
    }

    companion object {
        val platformDefault: NativeWeightMethod
            get() = if (Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1) {
                OVERRIDE
            } else VARIATION_SETTINGS

        fun candidates(mode: FontWeightMode): List<NativeWeightMethod> {
            val available = if (platformDefault == OVERRIDE) entries else entries.filter { it != OVERRIDE }
            return if (mode == FontWeightMode.AUTO) available else available.filter { it.name == mode.name }
        }
    }
}

internal data class NativeFontWeight(
    val support: FontWeightSupport,
    val method: NativeWeightMethod,
    // Optional same-source family used only for matching, never for native fallback.
    val matchingFace: Typeface? = null,
)

// One source and its selected weight method; absence of weight does not discard the face.
internal data class NativeMobileFont(
    val face: Typeface,
    val weight: NativeFontWeight?,
    val family: FontFamilyChoice = FontFamilyChoice.SYSTEM,
) {
    fun report(): NativeFontAxis.Report {
        val state = when (val support = weight?.support) {
            FontWeightSupport.Requested -> NativeFontAxis.State.Requested
            is FontWeightSupport.Continuous -> NativeFontAxis.State.Variable(support.axis)
            is FontWeightSupport.Discrete -> NativeFontAxis.State.Discrete(support.weights)
            null -> NativeFontAxis.State.Unavailable
        }
        return NativeFontAxis.Report(state, weight?.method?.let { FontWeightMode.valueOf(it.name) }, family)
    }
}
