package com.chaners.guiyuan.settings

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.text.TextRunShaper
import kotlinx.serialization.Serializable

@Serializable
internal enum class FontFamilyChoice(val familyName: String?) {
    SYSTEM(null),
    SANS("sans-serif"),
    CONDENSED("sans-serif-condensed"),
    SERIF("serif"),
    MONOSPACE("monospace"),
    MI_PRO("mipro"),
    MI_SANS("misans");

    // Android silently returns its default face for unknown family names.
    fun resolve(): Typeface? {
        when (this) {
            SANS -> return Typeface.SANS_SERIF
            SERIF -> return Typeface.SERIF
            MONOSPACE -> return Typeface.MONOSPACE
            else -> Unit
        }
        val name = familyName ?: return null
        return runCatching {
            Typeface.create(name, Typeface.NORMAL).takeIf { it.systemFontFamilyName == name }
        }.onFailure(NativeFontAxis::rethrowFatal).getOrNull()
    }

    companion object {
        fun fromStored(value: String?): FontFamilyChoice =
            entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}

@Serializable
internal data class FontSelection(
    val family: FontFamilyChoice = FontFamilyChoice.SYSTEM,
    val mode: FontWeightMode = FontWeightMode.AUTO,
)

// Resolve the actual family of the selected face for the relevant numeric/Latin glyphs.
// A generic Android family alias is not necessarily the installed font's family name.
internal fun Typeface.resolvedDisplayFamily(): String? {
    return try {
        val sample = "0123456789G"
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = this@resolvedDisplayFamily
            textSize = 32f
        }
        val glyphs = TextRunShaper.shapeTextRun(sample, 0, sample.length, 0, sample.length, 0f, 0f, false, paint)
        if (glyphs.glyphCount() == 0) return null
        val font = glyphs.getFont(0)
        if ((0 until glyphs.glyphCount()).any {
                val actual = glyphs.getFont(it)
                glyphs.getGlyphId(it) == 0 || actual.sourceIdentifier != font.sourceIdentifier ||
                    actual.ttcIndex != font.ttcIndex
            }
        ) return null
        val buffer = font.buffer.duplicate()
        if (buffer.remaining() !in 1..64 * 1024 * 1024) return null
        FontFamilyNames.displayName(buffer, font.ttcIndex)
    } catch (error: Throwable) {
        NativeFontAxis.rethrowFatal(error)
        null
    }
}
