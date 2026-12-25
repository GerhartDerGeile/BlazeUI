package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline

/**
 * SwiftUI's fill shape styles (`.fill.tertiary` …), the system's background fills for small shapes such as text fields.
 */
enum class BlazeFillShapeStyle {
    /** SwiftUI `.fill.tertiary`, UIKit `tertiarySystemFill`. */
    Tertiary,
}

internal val LocalGlassVibrancy = compositionLocalOf<(() -> Float)?> { null }

/**
 * Fills [shape] behind this view with a system fill, like SwiftUI's `.background(.fill.tertiary, in: shape)`:
 *
 * ```
 * BlazeTextField("Title", title, { title = it }, Modifier
 *     .background(BlazeFillShapeStyle.Tertiary, RoundedCornerShape(14.dp))
 *     .padding(horizontal = 14.dp, vertical = 12.dp))
 * ```
 * Light and dark come from the enclosing [BlazeUI] host. As on the iPhone the fill on a glass sheet is vibrant: it
 * darkens (light) or lightens (dark) the glass beneath it; on an opaque surface (the large sheet, a page) it is the plain
 * colour.
 */
fun Modifier.background(style: BlazeFillShapeStyle, shape: Shape = RectangleShape): Modifier = composed {
    val dark = isBlazeDark()
    val vibrancy = LocalGlassVibrancy.current
    drawBehind {
        val outline = shape.createOutline(size, layoutDirection, this)
        val v = vibrancy?.invoke()?.coerceIn(0f, 1f) ?: 0f
        if (v > 0f) {
            val (color, mode) = vibrantPaint(style.vibrantAmount(dark) * v, dark)
            drawOutline(outline, color, blendMode = mode)
        }
        if (v < 1f) {
            val plain = style.color(dark)
            drawOutline(outline, plain.copy(alpha = plain.alpha * (1f - v)))
        }
    }
}

internal fun BlazeFillShapeStyle.color(dark: Boolean): Color = when (this) {
    BlazeFillShapeStyle.Tertiary -> if (dark) Color(118, 118, 128, 61) else Color(118, 118, 128, 31)
}

internal fun BlazeFillShapeStyle.vibrantAmount(dark: Boolean): Float = when (this) {
    BlazeFillShapeStyle.Tertiary -> if (dark) 0.11f else 0.12f
}
