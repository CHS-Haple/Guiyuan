package com.chaners.guiyuan.settings

import android.graphics.Typeface
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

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
    @Transient val mode: FontWeightMode = FontWeightMode.AUTO,
)
