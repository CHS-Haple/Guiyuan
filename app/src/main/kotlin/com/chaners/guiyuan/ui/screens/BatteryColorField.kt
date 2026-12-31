package com.chaners.guiyuan.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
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
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isOutOfBounds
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
    val cursor by rememberUpdatedState(if (color == null) null else Offset(hue, saturation))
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
                        trackPaletteGesture(awaitFirstDown(), cursor) { picked, pickedHue ->
                            onColorChangedNow(picked, pickedHue)
                        }
                    }
                },
    ) {
        drawBatteryPaletteBackground(outlineColor)
        if (color != null) drawBatteryPaletteCursor(color, hue, saturation)
    }
}

internal suspend fun AwaitPointerEventScope.trackPaletteGesture(
    down: PointerInputChange,
    cursor: Offset?,
    onColorChanged: (Color, Float) -> Unit,
) {
    val measured = size
    if (measured.width <= 0 || measured.height <= 0) return
    val center = cursor?.let {
        batteryPaletteCursor(it.x, it.y, measured.width.toFloat(), measured.height.toFloat())
    }
    val hitRadius = viewConfiguration.minimumTouchTargetSize.width.toPx() / 2f
    val grab = center?.let { batteryPaletteGrab(down.position, it, hitRadius) }

    fun sample(point: Offset): Pair<Color, Float> =
        batteryPaletteSample(point, measured.width, measured.height)

    if (center == null || grab == null) {
        // A swipe from the color field away from its cursor belongs to the sheet.
        val up = awaitTrackTap(down) ?: return
        if (size != measured) return
        val (picked, pickedHue) = sample(up.position)
        onColorChanged(picked, pickedHue)
    } else {
        down.consume()
        val drag = awaitTouchSlopOrCancellation(down.id) { change, _ ->
            if (change.id == down.id && size == measured) change.consume()
        }
        if (drag == null) {
            val up = currentEvent.changes.singleOrNull() ?: return
            val slop = viewConfiguration.touchSlop
            if (up.id != down.id || !up.changedToUp() || size != measured ||
                up.isOutOfBounds(measured, extendedTouchPadding) ||
                (up.position - down.position).getDistanceSquared() > slop * slop
            ) return
            up.consume()
            val (picked, pickedHue) = sample(up.position)
            onColorChanged(picked, pickedHue)
            return
        }
        var last = sample(center)
        var change: PointerInputChange = drag
        while (size == measured) {
            val next = sample(change.position - grab)
            if (next != last) {
                last = next
                onColorChanged(next.first, next.second)
            }
            val moved = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (size != measured || moved.isConsumed) break
            moved.consume()
            if (!moved.pressed) break
            change = moved
        }
    }
}

/** The pointer owner validates the measured area before sampling. Preserve the 360° edge hue. */
internal fun batteryPaletteSample(point: Offset, width: Int, height: Int): Pair<Color, Float> {
    val hue = (point.x / width).coerceIn(0f, 1f) * 360f
    val saturation = (point.y / height).coerceIn(0f, 1f)
    return Color.hsv(hue % 360f, saturation, 1f) to hue
}

/** Shared drawing and hit geometry for the selected color. */
internal fun batteryPaletteCursor(hue: Float, saturation: Float, width: Float, height: Float): Offset =
    Offset(
        (hue / 360f * width).coerceIn(0f, width),
        (saturation / 100f * height).coerceIn(0f, height),
    )

internal fun batteryPaletteGrab(down: Offset, center: Offset, radius: Float): Offset? =
    (down - center).takeIf { it.getDistanceSquared() <= radius * radius }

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
    val center = batteryPaletteCursor(hue, saturation, size.width, size.height)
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
