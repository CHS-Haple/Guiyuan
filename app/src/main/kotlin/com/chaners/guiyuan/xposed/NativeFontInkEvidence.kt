package com.chaners.guiyuan.xposed

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect

// Bounded raster evidence, sampled only while verifying font candidates.
internal object NativeFontInkEvidence {
    // Sample actual pixels; duplicate nominal matches must never appear as separate steps.
    fun distinctInk(paints: List<Paint>, text: String): Boolean =
        distinctWeights(paints.withIndex().associate { it.index to it.value }, text).size == paints.size

    fun distinctWeights(paints: Map<Int, Paint>, text: String): List<Int> {
        if (paints.isEmpty()) return emptyList()
        val bounds = Rect()
        val envelope = Rect()
        for (paint in paints.values) {
            paint.getTextBounds(text, 0, text.length, bounds)
            if (!bounds.isEmpty) envelope.union(bounds)
        }
        val width = envelope.width() + 16
        val height = envelope.height() + 16
        if (envelope.isEmpty || width !in 16..2048 || height !in 16..256) return emptyList()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val pixels = IntArray(width * height)
            val samples = linkedMapOf<Int, ByteArray>()
            for ((weight, paint) in paints) {
                bitmap.eraseColor(Color.TRANSPARENT)
                canvas.drawText(text, 8f - envelope.left, 8f - envelope.top, paint)
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                // All probes use the same ink color; exact alpha comparison is sufficient.
                val ink = ByteArray(pixels.size) { (pixels[it] ushr 24).toByte() }
                if (ink.any { it != 0.toByte() } && samples.values.none { it.contentEquals(ink) }) {
                    samples[weight] = ink
                }
            }
            return samples.keys.toList()
        } finally {
            bitmap.recycle()
        }
    }
}
