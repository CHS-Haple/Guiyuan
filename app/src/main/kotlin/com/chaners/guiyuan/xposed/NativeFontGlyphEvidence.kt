package com.chaners.guiyuan.xposed

import android.graphics.Paint
import android.graphics.fonts.Font
import android.graphics.text.PositionedGlyphs
import android.graphics.text.TextRunShaper
import com.chaners.guiyuan.settings.FontAxes
import com.chaners.guiyuan.settings.FontFamilyNames
import com.chaners.guiyuan.settings.FontWeightAxis
import com.chaners.guiyuan.settings.NativeFontAxisPolicy
import kotlin.math.abs

internal const val NATIVE_FONT_MAX_BYTES = 64 * 1024 * 1024

// Read-only glyph identity, shaping and axis evidence; the probe owns candidate selection.
internal object NativeFontGlyphEvidence {
    fun familyNames(font: Font, cache: MutableMap<Pair<Int, Int>, Set<String>>): Set<String> =
        cache.getOrPut(font.sourceIdentifier to font.ttcIndex) {
            val buffer = font.buffer.duplicate()
            if (buffer.remaining() in 1..NATIVE_FONT_MAX_BYTES) FontFamilyNames.read(buffer, font.ttcIndex) else emptySet()
        }

    fun sameFace(before: Font, after: Font): Boolean =
        before.sourceIdentifier == after.sourceIdentifier && before.ttcIndex == after.ttcIndex

    fun validRun(original: PositionedGlyphs, candidate: PositionedGlyphs): Boolean =
        original.glyphCount() == candidate.glyphCount() &&
            candidate.advance.isFinite() && candidate.advance > 0f &&
            (0 until candidate.glyphCount()).all { original.getGlyphId(it) != 0 && candidate.getGlyphId(it) != 0 }

    fun preservesStyle(
        original: PositionedGlyphs,
        candidate: PositionedGlyphs,
        i: Int,
        allowNativeBold: Boolean = false,
    ): Boolean =
        (allowNativeBold || !candidate.getFakeBold(i) || original.getFakeBold(i)) &&
            original.getFakeItalic(i) == candidate.getFakeItalic(i) &&
            effectiveItalic(original, i) == effectiveItalic(candidate, i) &&
            nonWeightAxes(original.getFont(i).axes) == nonWeightAxes(candidate.getFont(i).axes)

    private fun effectiveItalic(glyphs: PositionedGlyphs, index: Int): Float {
        val override = glyphs.getItalicOverride(index)
        val font = glyphs.getFont(index)
        return if (override != PositionedGlyphs.NO_OVERRIDE) override
        else font.axes?.firstOrNull { it.tag == "ital" }?.styleValue ?: font.style.slant.toFloat()
    }

    fun effectiveWeight(glyphs: PositionedGlyphs, index: Int): Float {
        val override = glyphs.getWeightOverride(index)
        if (override != PositionedGlyphs.NO_OVERRIDE) return override
        val font = glyphs.getFont(index)
        return font.axes?.firstOrNull { it.tag == "wght" }?.styleValue ?: font.style.weight.toFloat()
    }

    fun shape(text: String, paint: Paint): PositionedGlyphs =
        TextRunShaper.shapeTextRun(text, 0, text.length, 0, text.length, 0f, 0f, false, paint)

    // Every tested glyph must have the same usable raw range; do not borrow a fallback face's axis.
    fun commonAxis(glyphs: PositionedGlyphs): FontWeightAxis? {
        if (glyphs.glyphCount() == 0) return null
        val axes = mutableMapOf<Pair<Int, Int>, FontWeightAxis>()
        for (index in 0 until glyphs.glyphCount()) {
            if (glyphs.getGlyphId(index) == 0) return null
            val font = glyphs.getFont(index)
            val key = font.sourceIdentifier to font.ttcIndex
            if (key in axes) continue
            val buffer = font.buffer.duplicate()
            if (buffer.remaining() !in 1..NATIVE_FONT_MAX_BYTES) return null
            val axis = NativeFontAxisPolicy.checked(FontAxes.weight(buffer, font.ttcIndex)) ?: return null
            axes[key] = axis
        }
        val low = axes.values.maxOfOrNull { it.min } ?: return null
        val high = axes.values.minOfOrNull { it.max } ?: return null
        if (low >= high) return null
        val default = axes.values.first().default.coerceIn(low, high)
        return FontWeightAxis(low, default, high)
    }

    fun matches(original: PositionedGlyphs, candidate: PositionedGlyphs, weight: Int): Boolean {
        if (!validRun(original, candidate)) return false
        for (index in 0 until candidate.glyphCount()) {
            if (!sameFace(original.getFont(index), candidate.getFont(index)) ||
                original.getGlyphId(index) != candidate.getGlyphId(index) ||
                !preservesStyle(original, candidate, index)
            ) return false
            val font = candidate.getFont(index)
            val override = candidate.getWeightOverride(index)
            val effective = if (override != PositionedGlyphs.NO_OVERRIDE) override
            else font.axes?.firstOrNull { it.tag == "wght" }?.styleValue ?: return false
            if (!effective.isFinite() || abs(effective - weight) > 0.5f) return false
        }
        return true
    }

    private fun nonWeightAxes(axes: Array<android.graphics.fonts.FontVariationAxis>?): Map<String, Float> =
        axes.orEmpty().filter { it.tag != "wght" && it.tag != "ital" }.associate { it.tag to it.styleValue }
}
