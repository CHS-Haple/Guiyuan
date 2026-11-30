package com.chaners.guiyuan.settings

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A sibling face may differ in glyph IDs and file identity, but not in family identity. */
internal object FontFamilyNames {
    fun read(font: ByteBuffer, faceIndex: Int): Set<String> {
        val data = font.slice().order(ByteOrder.BIG_ENDIAN)
        val size = data.limit().toLong()
        fun valid(at: Long, count: Long) = at >= 0 && count >= 0 && at <= size && count <= size - at
        fun u16(at: Long) = data.getShort(at.toInt()).toInt() and 0xffff
        fun u32(at: Long) = data.getInt(at.toInt()).toLong() and 0xffffffffL
        if (!valid(0, 12) || faceIndex < 0) return emptySet()
        val start = if (data.getInt(0) == 0x74746366) {
            val count = u32(8)
            val offset = 12L + faceIndex * 4L
            if (faceIndex.toLong() >= count || !valid(offset, 4)) return emptySet()
            u32(offset)
        } else {
            if (faceIndex != 0) return emptySet()
            0L
        }
        if (!valid(start, 12)) return emptySet()
        val tableCount = u16(start + 4)
        if (tableCount !in 1..4096 || !valid(start + 12, tableCount * 16L)) return emptySet()
        for (i in 0 until tableCount) {
            val entry = start + 12 + i * 16L
            if (data.getInt(entry.toInt()) != 0x6e616d65) continue
            val offset = u32(entry + 8)
            val length = u32(entry + 12)
            if (!valid(offset, length) || length < 6) return emptySet()
            val table = data.duplicate()
            table.position(offset.toInt())
            table.limit((offset + length).toInt())
            return names(table.slice().order(ByteOrder.BIG_ENDIAN))
        }
        return emptySet()
    }

    private fun names(table: ByteBuffer): Set<String> {
        fun u16(at: Int) = table.getShort(at).toInt() and 0xffff
        val count = u16(2)
        val storage = u16(4)
        if (count !in 1..4096 || 6 + count * 12 > table.limit() || storage < 6 + count * 12) return emptySet()
        val preferred = linkedSetOf<String>()
        val legacy = linkedSetOf<String>()
        for (i in 0 until count) {
            val at = 6 + i * 12
            val platform = u16(at)
            val nameId = u16(at + 6)
            if ((platform != 0 && platform != 3) || (nameId != 1 && nameId != 16)) continue
            val length = u16(at + 8)
            val start = storage + u16(at + 10)
            if (length !in 2..512 || length % 2 != 0 || start > table.limit() - length) continue
            val bytes = ByteArray(length)
            table.duplicate().apply { position(start) }.get(bytes)
            val name = String(bytes, Charsets.UTF_16BE).trim().lowercase()
            if (name.isNotEmpty() && name.none { it.isISOControl() }) {
                if (nameId == 16) preferred.add(name) else legacy.add(name)
            }
        }
        return preferred.ifEmpty { legacy }
    }
}
