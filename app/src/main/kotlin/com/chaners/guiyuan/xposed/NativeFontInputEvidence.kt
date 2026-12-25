package com.chaners.guiyuan.xposed

import com.chaners.guiyuan.settings.FontAxes
import com.chaners.guiyuan.settings.FontWeightSupport
import com.chaners.guiyuan.settings.FontWeightAxis
import com.chaners.guiyuan.settings.FontWeightMode
import java.io.File
import java.io.FileInputStream
import java.nio.channels.FileChannel

// Validate native font source hints before the weight candidate probe.
internal object NativeFontInputEvidence {
    // Cover the sandbox's network labels and the actual live label, not unused alphabets.
    private const val MOBILE_GLYPHS = "2345GAEHLT+"

    // A file supplies only an axis hint; shaping still verifies the captured face.
    fun fileAxis(path: String?, mode: FontWeightMode): FontWeightAxis? {
        if (path == null || mode == FontWeightMode.TYPEFACE) return null
        val axis = SysUiPresentationRuntime.optionalNativeRead {
            val file = File(path)
            if (!file.isFile || file.length() !in 1L..NATIVE_FONT_MAX_BYTES.toLong()) null
            else FileInputStream(file).channel.use { channel ->
                FontAxes.weight(channel.map(FileChannel.MapMode.READ_ONLY, 0L, channel.size()))
            }
        }
        return FontWeightSupport.continuous(axis)?.axis
    }

    fun mobileCoverage(label: String): String? = when {
        label.length > 24 -> null
        label.all { it in MOBILE_GLYPHS || it == '-' || it == '_' } -> MOBILE_GLYPHS
        else -> (MOBILE_GLYPHS + label.filterNot { it == '-' || it == '_' }).toSortedSet().joinToString("")
    }

}
