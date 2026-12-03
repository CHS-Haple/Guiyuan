package com.chaners.guiyuan.xposed.network

import android.content.Context
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.Paint
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.chaners.guiyuan.settings.FontSelection
import com.chaners.guiyuan.xposed.NativeStatusSlots
import com.chaners.guiyuan.xposed.SysUiPresentationRuntime.optionalNativeRead

/** Immutable evidence from the actual native TextView, never a retained View or mutable Paint. */
internal data class WifiStandardTextStyle(
    val placement: WifiStandardPlacement?,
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
    private data class ProbeKey(val configuration: Int, val selection: FontSelection)
    private var systemProbe: Pair<ProbeKey, WifiStandardTypography?>? = null

    // The same SystemUI setter used by MiuiWifiViewBinder. Probe a private TextView,
    // not the live status icon; native slot exclusion cannot suppress this capability.
    @Synchronized
    fun systemTypography(context: Context, selection: FontSelection): WifiStandardTypography? {
        val key = ProbeKey(context.resources.configuration.hashCode(), selection)
        systemProbe?.takeIf { it.first == key }?.let { return it.second }
        val result = optionalNativeRead {
            val appearance = context.resources.getIdentifier(
                "TextAppearance.StatusBar.WifiStandard", "style", context.packageName,
            )
            if (appearance == 0) return@optionalNativeRead null
            val text = TextView(context).apply { setTextAppearance(appearance) }
            val owner = context.classLoader.loadClass("com.miui.utils.configs.MiuiConfigs")
            val setter = owner.getMethod("setMiuiStatusBarWifiTypeface", Array<TextView>::class.java)
            check(setter.returnType == Void.TYPE)
            setter.invoke(null, arrayOf(text) as Any)
            val face = text.typeface ?: return@optionalNativeRead null
            WifiStandardTypography.resolve(face, text.fontVariationSettings, key.configuration, selection)
        }
        systemProbe = key to result
        return result
    }

    fun read(root: ViewGroup, selection: FontSelection): WifiStandardTextStyle? =
        optionalNativeRead { readNative(root, selection) }

    private fun readNative(root: ViewGroup, selection: FontSelection): WifiStandardTextStyle? {
        val text = NativeStatusSlots.findResourceView(root, "wifi_standard") as? TextView
            ?: return null
        val parent = text.parent as? FrameLayout ?: return null
        if (NativeStatusSlots.resourceEntryName(parent) != "wifi_group") return null
        val face = text.typeface ?: return null
        val signal = (NativeStatusSlots.findResourceView(root, "wifi_signal") as? ImageView)
            ?.takeIf { it.parent === parent }
        // Typeface evidence does not depend on measured dimensions or drawable bounds.
        val placement = signal?.let { resolvePlacement(text, it, parent) }
        return captureTextStyle(text, face, placement, selection)
    }

    // App-only preview: reconstruct the installed layout dimensions and text appearance.
    // The parasitic preview can additionally reuse the actual captured native style.
    fun preview(
        context: Context, resourceId: Int, selection: FontSelection, nativeWeight: Int? = null,
    ): WifiStandardTextStyle? =
        optionalNativeRead { readPreview(context, resourceId, selection, nativeWeight) }

    private fun readPreview(
        context: Context, resourceId: Int, selection: FontSelection, nativeWeight: Int?,
    ): WifiStandardTextStyle? {
        val placement = previewPlacement(context, resourceId) ?: return null
        val appearance = context.resources.getIdentifier(
            "TextAppearance.StatusBar.WifiStandard", "style", context.packageName,
        )
        if (appearance == 0) return null
        val text = TextView(context).apply { setTextAppearance(appearance) }
        val nativeFamily = Typeface.create("mipro-bold", Typeface.NORMAL)
        // The app cannot share a live SystemUI Typeface. Use its authenticated
        // report for the native baseline and the installed font family for local shaping.
        val weight = nativeWeight?.takeIf { it in 1..1000 }
        val face = when {
            nativeFamily.systemFontFamilyName?.startsWith("mipro") == true ->
                Typeface.create(nativeFamily, weight ?: 660, false)
            weight != null -> Typeface.create(text.typeface ?: nativeFamily, weight, false)
            else -> text.typeface ?: nativeFamily
        }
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
        return WifiStandardPlacement.fromBottomRight(
            width, height, standardWidth, standardHeight,
            textSize = previewDimension(context, "statusbar_wifi_standard_size"),
        )
    }

    private fun previewDimension(context: Context, name: String): Float {
        val id = context.resources.getIdentifier(name, "dimen", context.packageName)
        return if (id == 0) 0f else context.resources.getDimension(id)
    }

    private fun resolvePlacement(text: TextView, signal: ImageView, group: FrameLayout): WifiStandardPlacement? {
        val params = text.layoutParams as? FrameLayout.LayoutParams ?: return null
        if (params.gravity != BOTTOM_RIGHT || text.gravity != Gravity.CENTER ||
            params.width <= 0 || params.height <= 0
        ) return null
        if (group.width > 0 && group.height > 0 && signal.width > 0 && signal.height > 0) {
            val viewport = nativeViewport(signal)
            if (viewport != null) {
                val measured = WifiStandardPlacement.fromNativeViewport(
                    viewport,
                    group.width - group.paddingRight - params.rightMargin - params.width / 2f,
                    group.height - group.paddingBottom - params.bottomMargin - params.height / 2f,
                    text.textSize,
                )
                if (measured != null) return measured
            }
        }
        // status_bar_wifi_group_inner: wrap-content group and signal, match-parent
        // signal height, adjustViewBounds, fixed bottom-right standard container.
        // The represented slot may never be measured after Guiyuan takes ownership.
        val signalParams = signal.layoutParams as? FrameLayout.LayoutParams ?: return null
        if (group.layoutParams?.width != WRAP_CONTENT || signalParams.width != WRAP_CONTENT ||
            signalParams.height != MATCH_PARENT || !signal.adjustViewBounds
        ) return null
        val drawable = signal.drawable ?: return null
        return WifiStandardPlacement.fromBottomRight(
            drawable.intrinsicWidth.toFloat(), drawable.intrinsicHeight.toFloat(),
            params.width.toFloat(), params.height.toFloat(),
            rightInset = (params.rightMargin - signalParams.rightMargin - signal.paddingRight).toFloat(),
            bottomInset = (params.bottomMargin - signalParams.bottomMargin - signal.paddingBottom).toFloat(),
            textSize = text.textSize,
        )
    }

    private fun nativeViewport(signal: ImageView): WifiStandardPlacement.Viewport? {
        val drawable = signal.drawable ?: return null
        val bounds = RectF(drawable.bounds)
        if (bounds.isEmpty) return null
        signal.imageMatrix.mapRect(bounds)
        bounds.offset((signal.left + signal.paddingLeft).toFloat(), (signal.top + signal.paddingTop).toFloat())
        return WifiStandardPlacement.Viewport(bounds.left, bounds.top, bounds.width(), bounds.height())
    }

    private fun captureTextStyle(text: TextView, face: Typeface, placement: WifiStandardPlacement?, selection: FontSelection): WifiStandardTextStyle {
        val variation = text.fontVariationSettings
        return WifiStandardTextStyle(
            placement, face, text.includeFontPadding, text.paint.textScaleX,
            text.paint.textSkewX, text.paint.isFakeBoldText, variation,
            WifiStandardTypography.resolve(face, variation, text.resources.configuration.hashCode(), selection),
        )
    }
}
