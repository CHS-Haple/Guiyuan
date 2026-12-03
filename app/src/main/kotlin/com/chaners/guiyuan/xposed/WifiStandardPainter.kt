package com.chaners.guiyuan.xposed

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.chaners.guiyuan.xposed.network.WifiStandardTextStyle

/** One text layout is used for the digit and its actual ink avoidance envelope. */
internal class WifiStandardPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Rect()

    data class Glyph(
        val text: String,
        val centerX: Float,
        val baseline: Float,
        val bounds: StatusPainter.TransitionBounds,
    )

    fun layout(
        number: Int,
        style: WifiStandardTextStyle,
        viewport: StatusPainter.TransitionBounds,
        scale: Float,
        requestedWeight: Int,
    ): Glyph? {
        val position = style.placement.inViewport(
            viewport.left, viewport.top, viewport.width, viewport.height, scale,
        )
        if (!position.textSize.isFinite() || position.textSize <= 0f) return null
        style.applyTo(paint, position.textSize)
        if (requestedWeight > 0) applyWeight(style, requestedWeight, position.textSize)
        val text = number.toString()
        val metrics = paint.fontMetrics
        val top = if (style.includeFontPadding) metrics.top else metrics.ascent
        val bottom = if (style.includeFontPadding) metrics.bottom else metrics.descent
        val baseline = position.centerY - (top + bottom) / 2f
        paint.getTextBounds(text, 0, text.length, ink)
        val startX = position.centerX - paint.measureText(text) / 2f
        return Glyph(
            text, position.centerX, baseline,
            StatusPainter.TransitionBounds(
                startX + ink.left, baseline + ink.top,
                startX + ink.right, baseline + ink.bottom,
            ),
        )
    }

    private fun applyWeight(style: WifiStandardTextStyle, requested: Int, size: Float) {
        val weight = style.typography.font?.weight ?: return
        val applied = SysUiPresentationRuntime.optionalNativeRead {
            weight.matchingFace?.let { paint.typeface = it }
            weight.method.apply(paint, weight.support.resolve(requested))
        } == true
        if (!applied) style.applyTo(paint, size)
    }

    fun draw(canvas: Canvas, glyph: Glyph, tint: Int, opacity: Float) {
        paint.color = tint
        paint.alpha = VisualIntensity.resolveCanvasAlpha(tint, 255, opacity)
        canvas.drawText(glyph.text, glyph.centerX, glyph.baseline, paint)
    }
}
