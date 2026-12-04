package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.chaners.guiyuan.R
import top.yukonga.miuix.kmp.theme.MiuixTheme

// The pinned MIUIX ColorPalette always includes alpha. Battery colors are opaque.
@Composable
internal fun BatteryColorField(
    color: Color?,
    hue: Float,
    saturation: Float,
    onColorChanged: (Color, Float) -> Unit,
) {
    val onColorChangedNow by rememberUpdatedState(onColorChanged)
    val paletteDescription = stringResource(R.string.battery_color_visual_picker)
    val outlineColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.16f)

    Canvas(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(180.dp)
                .semantics { contentDescription = paletteDescription }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (size.width <= 0 || size.height <= 0) return@awaitEachGesture

                        fun sample(point: Offset): Pair<Color, Float> =
                            batteryPaletteSample(point, size.width, size.height)

                        var last = sample(down.position)
                        onColorChangedNow(last.first, last.second)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed || change.isConsumed) break
                            val next = sample(change.position)
                            if (next != last) {
                                last = next
                                onColorChangedNow(next.first, next.second)
                            }
                            change.consume()
                        }
                    }
                },
    ) {
        drawBatteryPaletteBackground(outlineColor)
        if (color != null) drawBatteryPaletteCursor(color, hue, saturation)
    }
}

/** The pointer owner validates the measured area before sampling. Preserve the 360° edge hue. */
internal fun batteryPaletteSample(point: Offset, width: Int, height: Int): Pair<Color, Float> {
    val hue = (point.x / width).coerceIn(0f, 1f) * 360f
    val saturation = (point.y / height).coerceIn(0f, 1f)
    return Color.hsv(hue % 360f, saturation, 1f) to hue
}

private fun DrawScope.drawBatteryPaletteBackground(outlineColor: Color) {
    val round = CornerRadius(16.dp.toPx())
    drawRoundRect(
        brush = Brush.horizontalGradient(
            listOf(
                Color.Red,
                Color.Yellow,
                Color.Green,
                Color.Cyan,
                Color.Blue,
                Color.Magenta,
                Color.Red,
            ),
        ),
        cornerRadius = round,
    )
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(Color.White, Color.Transparent)),
        cornerRadius = round,
    )
    // Draw the outline below the cursor so the cursor occludes it at the edge.
    drawRoundRect(
        color = outlineColor,
        cornerRadius = round,
        style = Stroke(width = 1.dp.toPx()),
    )
}

private fun DrawScope.drawBatteryPaletteCursor(
    color: Color,
    hue: Float,
    saturation: Float,
) {
    val radius = 11.dp.toPx()
    val center =
        Offset(
            (hue / 360f * size.width).coerceIn(0f, size.width),
            (saturation / 100f * size.height).coerceIn(0f, size.height),
        )
    // Opaque mask hides the palette outline beneath the translucent halo.
    drawCircle(
        color = color,
        radius = radius + 3.dp.toPx(),
        center = center,
    )
    drawCircle(
        color = Color.Black.copy(alpha = 0.28f),
        radius = radius + 1.dp.toPx(),
        center = center,
        style = Stroke(width = 4.dp.toPx()),
    )
    drawCircle(
        color = Color.White,
        radius = radius,
        center = center,
        style = Stroke(width = 3.dp.toPx()),
    )
}
