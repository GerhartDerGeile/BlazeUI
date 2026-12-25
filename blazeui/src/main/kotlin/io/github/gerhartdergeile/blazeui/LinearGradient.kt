package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp

/**
 * A point in a view as fractions of its size, as SwiftUI's `UnitPoint`: [x] from the left edge (0) to the right (1),
 * [y] from the top (0) to the bottom (1).
 */
@Immutable
data class BlazeUnitPoint(val x: Float, val y: Float) {
    companion object {
        val zero = BlazeUnitPoint(0f, 0f)
        val center = BlazeUnitPoint(0.5f, 0.5f)
        val leading = BlazeUnitPoint(0f, 0.5f)
        val trailing = BlazeUnitPoint(1f, 0.5f)
        val top = BlazeUnitPoint(0.5f, 0f)
        val bottom = BlazeUnitPoint(0.5f, 1f)
        val topLeading = BlazeUnitPoint(0f, 0f)
        val topTrailing = BlazeUnitPoint(1f, 0f)
        val bottomLeading = BlazeUnitPoint(0f, 1f)
        val bottomTrailing = BlazeUnitPoint(1f, 1f)
    }
}

/**
 * A linear gradient, as SwiftUI's `LinearGradient(colors:startPoint:endPoint)`: [colors] evenly spaced from
 * [startPoint] to [endPoint] of the area it fills. Use it wherever Compose takes a [Brush]:
 *
 * The colours mix as SwiftUI mixes them by default, perceptually, which is the Oklab blend. Compose's
 * `Brush.verticalGradient` mixes the sRGB values directly (SwiftUI's `.device`); between purple and orange its middle
 * is up to 15 levels darker in green and blue.
 */
fun BlazeLinearGradient(colors: List<Color>, startPoint: BlazeUnitPoint, endPoint: BlazeUnitPoint): Brush = when (colors.size) {
    0 -> SolidColor(Color.Transparent)
    1 -> SolidColor(colors[0])
    else -> PerceptualLinearGradient(colors, startPoint, endPoint)
}

internal fun perceptualStops(colors: List<Color>): Pair<List<Color>, List<Float>> {
    val segments = colors.size - 1
    val out = ArrayList<Color>(segments * SAMPLES_PER_SEGMENT + 1)
    val at = ArrayList<Float>(segments * SAMPLES_PER_SEGMENT + 1)
    for (i in 0 until segments) for (k in 0 until SAMPLES_PER_SEGMENT) {
        val f = k / SAMPLES_PER_SEGMENT.toFloat()
        out += lerp(colors[i], colors[i + 1], f)
        at += (i + f) / segments
    }
    out += colors.last(); at += 1f
    return out to at
}

private const val SAMPLES_PER_SEGMENT = 32

private class PerceptualLinearGradient(
    private val colors: List<Color>,
    private val startPoint: BlazeUnitPoint,
    private val endPoint: BlazeUnitPoint,
) : ShaderBrush() {
    private val stops = perceptualStops(colors)

    override fun createShader(size: Size): Shader = LinearGradientShader(
        from = Offset(startPoint.x * size.width, startPoint.y * size.height),
        to = Offset(endPoint.x * size.width, endPoint.y * size.height),
        colors = stops.first, colorStops = stops.second,
    )

    override fun equals(other: Any?): Boolean = other is PerceptualLinearGradient && other.colors == colors &&
        other.startPoint == startPoint && other.endPoint == endPoint

    override fun hashCode(): Int = (colors.hashCode() * 31 + startPoint.hashCode()) * 31 + endPoint.hashCode()
}
