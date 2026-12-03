package com.chaners.guiyuan.xposed.network

import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.Paint
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.chaners.guiyuan.xposed.NativeStatusSlots
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime.optionalNativeRead

/** Immutable evidence from the actual native TextView, never a retained View or mutable Paint. */
internal data class WifiStandardTextStyle(
    val placement: WifiStandardPlacement,
    val typeface: Typeface,
    val includeFontPadding: Boolean,
    val textScaleX: Float,
    val textSkewX: Float,
    val fakeBold: Boolean,
) {
    fun applyTo(paint: Paint, textSize: Float) {
        paint.typeface = typeface
        paint.textSize = textSize
        paint.textScaleX = textScaleX
        paint.textSkewX = textSkewX
        paint.isFakeBoldText = fakeBold
        paint.textAlign = Paint.Align.CENTER
    }
}

/** Read the verified wifi_group layout; do not infer size from frequency or a custom setting icon. */
internal object WifiStandardNativeStyle {
    private const val BOTTOM_RIGHT = Gravity.BOTTOM or Gravity.RIGHT

    fun read(root: ViewGroup): WifiStandardTextStyle? = optionalNativeRead {
        val text = NativeStatusSlots.findResourceView(root, "wifi_standard") as? TextView
            ?: return@optionalNativeRead null
        val signal = NativeStatusSlots.findResourceView(root, "wifi_signal") as? ImageView
            ?: return@optionalNativeRead null
        val parent = text.parent as? FrameLayout ?: return@optionalNativeRead null
        if (signal.parent !== parent || NativeStatusSlots.resourceEntryName(parent) != "wifi_group") {
            return@optionalNativeRead null
        }
        resolve(text, signal, parent)
    }

    private fun resolve(text: TextView, signal: ImageView, group: FrameLayout): WifiStandardTextStyle? {
        val params = text.layoutParams as? FrameLayout.LayoutParams ?: return null
        if (params.gravity != BOTTOM_RIGHT || text.gravity != Gravity.CENTER ||
            params.width <= 0 || params.height <= 0 || group.width <= 0 || group.height <= 0
        ) return null
        val drawable = signal.drawable ?: return null
        val bounds = RectF(drawable.bounds)
        if (bounds.isEmpty) return null
        signal.imageMatrix.mapRect(bounds)
        bounds.offset((signal.left + signal.paddingLeft).toFloat(), (signal.top + signal.paddingTop).toFloat())
        val centerX = group.width - group.paddingRight - params.rightMargin - params.width / 2f
        val centerY = group.height - group.paddingBottom - params.bottomMargin - params.height / 2f
        val placement = WifiStandardPlacement.fromNativeViewport(
            bounds.left, bounds.top, bounds.width(), bounds.height(), centerX, centerY, text.textSize,
        ) ?: return null
        val face = text.typeface ?: return null
        return WifiStandardTextStyle(
            placement, face, text.includeFontPadding, text.paint.textScaleX,
            text.paint.textSkewX, text.paint.isFakeBoldText,
        )
    }
}
