package com.chaners.guiyuan.settings

import java.nio.ByteBuffer

internal data class FontWeightAxis(val min: Float, val default: Float, val max: Float)

internal object FontAxes {
    private const val FVAR = 0x66766172
    private const val WGHT = 0x77676874

    fun weight(font: ByteBuffer, faceIndex: Int? = null): FontWeightAxis? {
        val table = SfntTables.read(font, faceIndex, FVAR) ?: return null
        if (table.limit() < 16) return null
        val axesOffset = table.getShort(4).toInt() and 0xffff
        val axisCount = table.getShort(8).toInt() and 0xffff
        val axisSize = table.getShort(10).toInt() and 0xffff
        if (axisCount !in 1..64 || axesOffset < 16 || axisSize < 20 ||
            axesOffset + axisCount * axisSize.toLong() > table.limit()
        ) return null
        for (axis in 0 until axisCount) {
            val at = axesOffset + axis * axisSize
            if (table.getInt(at) != WGHT) continue
            val min = table.getInt(at + 4) / 65536f
            val default = table.getInt(at + 8) / 65536f
            val max = table.getInt(at + 12) / 65536f
            if (min <= 0 || min > default || default > max || max > 10000) return null
            return FontWeightAxis(min, default, max)
        }
        return null
    }
}
