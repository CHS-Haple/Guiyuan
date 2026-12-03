package com.chaners.guiyuan.xposed

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.chaners.guiyuan.settings.FontFamilyChoice
import com.chaners.guiyuan.settings.FontSelection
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
        selection: FontSelection,
    ): Glyph? {
        val placement = style.placement ?: return null
        val position = placement.inViewport(
            viewport.left, viewport.top, viewport.width, viewport.height, scale,
        )
        if (!position.textSize.isFinite() || position.textSize <= 0f) return null
        // A stale report must not apply a previous font or weight method.
        val typography = style.typography.takeIf { it.selection == selection }
        val font = typography?.font
        val selectedFace = font?.takeIf { it.family != FontFamilyChoice.SYSTEM }?.face
        style.applyTo(paint, position.textSize, selectedFace)
        val requested = requestedWeight.takeIf { it > 0 }
            ?: typography?.nativeWeight?.takeIf { selectedFace != null }
        if (requested != null && font != null && !applyWeight(font, requested)) {
            style.applyTo(paint, position.textSize, selectedFace)
        }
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

    private fun applyWeight(font: NativeMobileFont, requested: Int): Boolean {
        val weight = font.weight ?: return false
        return SysUiPresentationRuntime.optionalNativeRead {
            weight.matchingFace?.let { paint.typeface = it }
            weight.method.apply(paint, weight.support.resolve(requested))
        } == true
    }

    fun draw(canvas: Canvas, glyph: Glyph, tint: Int, opacity: Float) {
        paint.color = tint
        paint.alpha = VisualIntensity.resolveCanvasAlpha(tint, 255, opacity)
        canvas.drawText(glyph.text, glyph.centerX, glyph.baseline, paint)
    }
}
