package com.chaners.guiyuan.xposed.network

import android.content.Context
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
    val variation: String?,
    val typography: WifiStandardTypography,
) {
    fun applyTo(paint: Paint, textSize: Float) {
        paint.reset()
        paint.isAntiAlias = true
        paint.typeface = typeface
        if (!variation.isNullOrBlank()) paint.setFontVariationSettings(variation)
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

    // App-only preview: reconstruct the installed layout dimensions and text appearance.
    // The parasitic preview can additionally reuse the actual captured native style.
    fun preview(context: Context, resourceId: Int): WifiStandardTextStyle? = optionalNativeRead {
        val resources = context.resources
        val pkg = context.packageName
        fun dim(name: String): Float {
            val id = resources.getIdentifier(name, "dimen", pkg)
            return if (id == 0) 0f else resources.getDimension(id)
        }
        val signal = resources.getDrawable(resourceId, context.theme)
        val width = signal.intrinsicWidth.toFloat()
        val height = signal.intrinsicHeight.toFloat()
        val standardWidth = dim("status_bar_wifi_standard_width")
        val standardHeight = dim("status_bar_wifi_standard_height")
        val size = dim("statusbar_wifi_standard_size")
        if (standardWidth <= 0f || standardHeight <= 0f) return@optionalNativeRead null
        val placement = WifiStandardPlacement.fromNativeViewport(
            0f, 0f, width, height, width - standardWidth / 2f, height - standardHeight / 2f, size,
        ) ?: return@optionalNativeRead null
        val appearance = resources.getIdentifier("TextAppearance.StatusBar.WifiStandard", "style", pkg)
        if (appearance == 0) return@optionalNativeRead null
        val text = TextView(context).apply { setTextAppearance(appearance) }
        val nativeFamily = Typeface.create("mipro-bold", Typeface.NORMAL)
        val face = if (nativeFamily.systemFontFamilyName?.startsWith("mipro") == true) {
            Typeface.create(nativeFamily, 660, false)
        } else nativeFamily
        WifiStandardTextStyle(
            placement, face, text.includeFontPadding, text.paint.textScaleX,
            text.paint.textSkewX, text.paint.isFakeBoldText, text.fontVariationSettings,
            WifiStandardTypography.resolve(face, text.fontVariationSettings, resources.configuration.hashCode()),
        )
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
            text.paint.textSkewX, text.paint.isFakeBoldText, text.fontVariationSettings,
            WifiStandardTypography.resolve(face, text.fontVariationSettings, text.resources.configuration.hashCode()),
        )
    }
}
