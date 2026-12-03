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
import com.chaners.guiyuan.settings.FontSelection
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
    fun withSelection(selection: FontSelection): WifiStandardTextStyle =
        if (typography.selection == selection) this else copy(
            typography = WifiStandardTypography.resolve(typeface, variation, typography.configuration, selection),
        )

    fun applyTo(paint: Paint, textSize: Float, selectedFace: Typeface? = null) {
        paint.reset()
        paint.isAntiAlias = true
        paint.typeface = selectedFace ?: typeface
        if (selectedFace == null && !variation.isNullOrBlank()) paint.setFontVariationSettings(variation)
        paint.textSize = textSize
        paint.textScaleX = textScaleX
        paint.textSkewX = textSkewX
        paint.isFakeBoldText = fakeBold && selectedFace == null
        paint.textAlign = Paint.Align.CENTER
    }
}

/** Read the verified wifi_group layout; do not infer size from frequency or a custom setting icon. */
internal object WifiStandardNativeStyle {
    private const val BOTTOM_RIGHT = Gravity.BOTTOM or Gravity.RIGHT

    fun read(root: ViewGroup, selection: FontSelection): WifiStandardTextStyle? =
        optionalNativeRead { readNative(root, selection) }

    private fun readNative(root: ViewGroup, selection: FontSelection): WifiStandardTextStyle? {
        val text = NativeStatusSlots.findResourceView(root, "wifi_standard") as? TextView
            ?: return null
        val signal = NativeStatusSlots.findResourceView(root, "wifi_signal") as? ImageView
            ?: return null
        val parent = text.parent as? FrameLayout ?: return null
        if (signal.parent !== parent || NativeStatusSlots.resourceEntryName(parent) != "wifi_group") {
            return null
        }
        return resolve(text, signal, parent, selection)
    }

    // App-only preview: reconstruct the installed layout dimensions and text appearance.
    // The parasitic preview can additionally reuse the actual captured native style.
    fun preview(context: Context, resourceId: Int, selection: FontSelection): WifiStandardTextStyle? =
        optionalNativeRead { readPreview(context, resourceId, selection) }

    private fun readPreview(context: Context, resourceId: Int, selection: FontSelection): WifiStandardTextStyle? {
        val placement = previewPlacement(context, resourceId) ?: return null
        val appearance = context.resources.getIdentifier(
            "TextAppearance.StatusBar.WifiStandard", "style", context.packageName,
        )
        if (appearance == 0) return null
        val text = TextView(context).apply { setTextAppearance(appearance) }
        val nativeFamily = Typeface.create("mipro-bold", Typeface.NORMAL)
        val face = if (nativeFamily.systemFontFamilyName?.startsWith("mipro") == true) {
            Typeface.create(nativeFamily, 660, false)
        } else nativeFamily
        return captureTextStyle(text, face, placement, selection)
    }

    private fun previewPlacement(context: Context, resourceId: Int): WifiStandardPlacement? {
        val resources = context.resources
        val signal = resources.getDrawable(resourceId, context.theme)
        val width = signal.intrinsicWidth.toFloat()
        val height = signal.intrinsicHeight.toFloat()
        val standardWidth = previewDimension(context, "status_bar_wifi_standard_width")
        val standardHeight = previewDimension(context, "status_bar_wifi_standard_height")
        if (standardWidth <= 0f || standardHeight <= 0f) return null
        return WifiStandardPlacement.fromNativeViewport(
            WifiStandardPlacement.Viewport(0f, 0f, width, height),
            width - standardWidth / 2f, height - standardHeight / 2f,
            previewDimension(context, "statusbar_wifi_standard_size"),
        )
    }

    private fun previewDimension(context: Context, name: String): Float {
        val id = context.resources.getIdentifier(name, "dimen", context.packageName)
        return if (id == 0) 0f else context.resources.getDimension(id)
    }

    private fun resolve(text: TextView, signal: ImageView, group: FrameLayout, selection: FontSelection): WifiStandardTextStyle? {
        val params = text.layoutParams as? FrameLayout.LayoutParams ?: return null
        if (!validNativeContainer(text, params, group)) return null
        val viewport = nativeViewport(signal) ?: return null
        val centerX = group.width - group.paddingRight - params.rightMargin - params.width / 2f
        val centerY = group.height - group.paddingBottom - params.bottomMargin - params.height / 2f
        val placement = WifiStandardPlacement.fromNativeViewport(
            viewport, centerX, centerY, text.textSize,
        ) ?: return null
        val face = text.typeface ?: return null
        return captureTextStyle(text, face, placement, selection)
    }

    private fun validNativeContainer(text: TextView, params: FrameLayout.LayoutParams, group: FrameLayout): Boolean =
        params.gravity == BOTTOM_RIGHT && text.gravity == Gravity.CENTER &&
            params.width > 0 && params.height > 0 && group.width > 0 && group.height > 0

    private fun nativeViewport(signal: ImageView): WifiStandardPlacement.Viewport? {
        val drawable = signal.drawable ?: return null
        val bounds = RectF(drawable.bounds)
        if (bounds.isEmpty) return null
        signal.imageMatrix.mapRect(bounds)
        bounds.offset((signal.left + signal.paddingLeft).toFloat(), (signal.top + signal.paddingTop).toFloat())
        return WifiStandardPlacement.Viewport(bounds.left, bounds.top, bounds.width(), bounds.height())
    }

    private fun captureTextStyle(text: TextView, face: Typeface, placement: WifiStandardPlacement, selection: FontSelection): WifiStandardTextStyle {
        val variation = text.fontVariationSettings
        return WifiStandardTextStyle(
            placement, face, text.includeFontPadding, text.paint.textScaleX,
            text.paint.textSkewX, text.paint.isFakeBoldText, variation,
            WifiStandardTypography.resolve(face, variation, text.resources.configuration.hashCode(), selection),
        )
    }
}
