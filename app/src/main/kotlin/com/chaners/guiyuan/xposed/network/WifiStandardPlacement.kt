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

    companion object {
        fun fromNativeViewport(
            viewportLeft: Float,
            viewportTop: Float,
            viewportWidth: Float,
            viewportHeight: Float,
            containerCenterX: Float,
            containerCenterY: Float,
            textSize: Float,
        ): WifiStandardPlacement? {
            if (!positiveFinite(viewportWidth) || !positiveFinite(viewportHeight) || !positiveFinite(textSize)) {
                return null
            }
            val x = (containerCenterX - viewportLeft) / viewportWidth
            val y = (containerCenterY - viewportTop) / viewportHeight
            if (x !in -0.5f..1.5f || y !in -0.5f..1.5f) return null
            return WifiStandardPlacement(x, y, textSize / viewportWidth)
        }

        private fun positiveFinite(value: Float): Boolean = value.isFinite() && value > 0f
    }
}
