package com.chaners.guiyuan.settings

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Shared bounded SFNT/TTC directory reader; table offsets are file-relative. */
internal object SfntTables {
    private const val TTC = 0x74746366
    private val signatures = setOf(0x00010000, 0x4f54544f, 0x74727565, 0x74797031)

    fun read(font: ByteBuffer, faceIndex: Int?, tag: Int): ByteBuffer? {
        val data = font.slice().order(ByteOrder.BIG_ENDIAN)
        val start = faceOffset(data, faceIndex) ?: return null
        if (!data.contains(start, 12) || data.getInt(start.toInt()) !in signatures) return null
        val count = data.u16(start + 4)
        if (count !in 1..4096 || !data.contains(start + 12, count * 16L)) return null
        for (index in 0 until count) {
            val entry = start + 12 + index * 16L
            if (data.getInt(entry.toInt()) != tag) continue
            val offset = data.u32(entry + 8)
            val length = data.u32(entry + 12)
            if (!data.contains(offset, length)) return null
            data.position(offset.toInt())
            data.limit((offset + length).toInt())
            return data.slice().order(ByteOrder.BIG_ENDIAN)
        }
        return null
    }

    // An unspecified index is safe only for a single-face font.
    private fun faceOffset(data: ByteBuffer, faceIndex: Int?): Long? {
        if (!data.contains(0, 12) || (faceIndex != null && faceIndex < 0)) return null
        if (data.getInt(0) != TTC) return 0L.takeIf { faceIndex == null || faceIndex == 0 }
        val count = data.u32(8)
        val index = faceIndex ?: if (count == 1L) 0 else return null
        val offset = 12L + index * 4L
        if (count !in 1L..4096L || index.toLong() >= count || !data.contains(offset, 4)) return null
        return data.u32(offset)
    }

    private fun ByteBuffer.contains(at: Long, bytes: Long): Boolean =
        at >= 0 && bytes >= 0 && at <= limit().toLong() && bytes <= limit().toLong() - at

    private fun ByteBuffer.u16(at: Long): Int = getShort(at.toInt()).toInt() and 0xffff
    private fun ByteBuffer.u32(at: Long): Long = getInt(at.toInt()).toLong() and 0xffffffffL
}
