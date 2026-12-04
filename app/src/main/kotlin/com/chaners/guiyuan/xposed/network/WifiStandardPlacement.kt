package com.chaners.guiyuan.xposed.network

/**
 * The standard's native container is anchored to the bottom-right of wifi_group.
 * Keep its normalized center and text size in the signal drawable's viewport,
 * not in the module's independently scaled optical ink bounds.
 */
internal data class WifiStandardPlacement(
    val centerX: Float,
    val centerY: Float,
    val textSizePerWidth: Float,
) {
    fun inViewport(left: Float, top: Float, width: Float, height: Float, scale: Float): Glyph =
        Glyph(
            centerX = left + width * centerX,
            centerY = top + height * centerY,
            textSize = width * textSizePerWidth * scale,
        )

    data class Glyph(val centerX: Float, val centerY: Float, val textSize: Float)

    data class Viewport(val left: Float, val top: Float, val width: Float, val height: Float) {
        val hasValidSize: Boolean get() = positiveFinite(width) && positiveFinite(height)
    }

    /** Native standard container dimensions and margins in the signal viewport. */
    data class BottomRightContainer(
        val width: Float,
        val height: Float,
        val rightInset: Float = 0f,
        val bottomInset: Float = 0f,
    )

    companion object {
        // The OEM standard container is fixed-size and bottom-right anchored;
        // intrinsic signal geometry remains available for an excluded native slot.
        fun fromBottomRight(
            viewport: Viewport,
            container: BottomRightContainer,
            textSize: Float,
        ): WifiStandardPlacement? {
            if (!positiveFinite(container.width) || !positiveFinite(container.height)) return null
            return fromNativeViewport(
                viewport,
                viewport.left + viewport.width - container.rightInset - container.width / 2f,
                viewport.top + viewport.height - container.bottomInset - container.height / 2f,
                textSize,
            )
        }

        fun fromNativeViewport(
            viewport: Viewport,
            containerCenterX: Float,
            containerCenterY: Float,
            textSize: Float,
        ): WifiStandardPlacement? {
            if (!viewport.hasValidSize || !positiveFinite(textSize)) return null
            val x = (containerCenterX - viewport.left) / viewport.width
            val y = (containerCenterY - viewport.top) / viewport.height
            if (x !in -0.5f..1.5f || y !in -0.5f..1.5f) return null
            return WifiStandardPlacement(x, y, textSize / viewport.width)
        }

        private fun positiveFinite(value: Float): Boolean = value.isFinite() && value > 0f
    }
}
