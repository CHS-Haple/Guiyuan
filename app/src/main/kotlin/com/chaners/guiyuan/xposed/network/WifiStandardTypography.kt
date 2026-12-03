package com.chaners.guiyuan.xposed.network

import android.graphics.Paint
import android.graphics.Typeface
import com.chaners.guiyuan.settings.FontSelection
import com.chaners.guiyuan.settings.NativeFontAxis
import com.chaners.guiyuan.xposed.NativeFontGlyphEvidence
import com.chaners.guiyuan.xposed.NativeFontWeightProbe
import com.chaners.guiyuan.xposed.NativeMobileFont
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime.optionalNativeRead
import kotlin.math.roundToInt

/** Only the actual native digit face is eligible; do not borrow another indicator's report. */
internal data class WifiStandardTypography(
    val font: NativeMobileFont?,
    val nativeWeight: Int,
) {
    fun report(): NativeFontAxis.Report =
        (font?.report() ?: NativeFontAxis.Report(NativeFontAxis.State.Unavailable))
            .copy(nativeWeight = nativeWeight)

    companion object {
        private data class Key(val face: Typeface, val variation: String?, val config: Int)
        private var cached: Pair<Key, WifiStandardTypography>? = null
        private const val DIGITS = "4567"

        @Synchronized
        fun resolve(face: Typeface, variation: String?, config: Int): WifiStandardTypography {
            val key = Key(face, variation, config)
            cached?.takeIf { it.first == key }?.let { return it.second }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = face
                textSize = 32f
                if (!variation.isNullOrBlank()) setFontVariationSettings(variation)
            }
            val effective = paint.typeface ?: face
            val native = optionalNativeRead {
                val shaped = NativeFontGlyphEvidence.shape(DIGITS, paint)
                if (shaped.glyphCount() == 0) null
                else NativeFontGlyphEvidence.effectiveWeight(shaped, 0).roundToInt().takeIf { it in 1..1000 }
            } ?: face.weight.coerceIn(1, 1000)
            val result = WifiStandardTypography(
                NativeFontWeightProbe.mobile(effective, DIGITS, FontSelection()), native,
            )
            cached = key to result
            return result
        }
    }
}
