package com.chaners.guiyuan.settings

import java.nio.ByteBuffer

/** A sibling face may differ in glyph IDs and file identity, but not in family identity. */
internal object FontFamilyNames {
    fun read(font: ByteBuffer, faceIndex: Int): Set<String> =
        familyNames(font, faceIndex, normalize = true)

    fun displayName(font: ByteBuffer, faceIndex: Int): String? =
        familyNames(font, faceIndex, normalize = false).firstOrNull()

    private fun familyNames(font: ByteBuffer, faceIndex: Int, normalize: Boolean): Set<String> =
        SfntTables.read(font, faceIndex, 0x6e616d65)?.let { names(it, normalize) }.orEmpty()

    private fun names(table: ByteBuffer, normalize: Boolean): Set<String> {
        fun u16(at: Int) = table.getShort(at).toInt() and 0xffff
        if (table.limit() < 6 || u16(0) !in 0..1) return emptySet()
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
            val raw = String(bytes, Charsets.UTF_16BE).trim()
            val name = if (normalize) raw.lowercase() else raw
            if (name.isNotEmpty() && name.none { it.isISOControl() }) {
                if (nameId == 16) preferred.add(name) else legacy.add(name)
            }
        }
        return preferred.ifEmpty { legacy }
    }
}
