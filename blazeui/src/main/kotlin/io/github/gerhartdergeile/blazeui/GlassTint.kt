package io.github.gerhartdergeile.blazeui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces

internal class GlassTint(val color: Color, val dark: Boolean) {
    val matrix: FloatArray = matrix(color, dark)
    val maskOutsetDp: Float = if (dark) 0f else 0.53333336f

    companion object {
        private const val LIGHT_SATURATION = 1.2f
        private const val LIGHT_LIGHTNESS = 0.6f
        private const val DARK_SATURATION = 0.95f
        private const val DARK_LIGHTNESS = 1.1f
        private const val LUMA_BLACK = 0.15f
        private const val LUMA_WHITE_LIGHT = 1f
        private const val LUMA_WHITE_DARK = 0.75f
        private val LUMA = floatArrayOf(0.2126f, 0.7152f, 0.0722f)
        private const val GRAY_EPSILON = 3.4527e-4f

        fun isSupported(color: Color): Boolean {
            val c = color.convert(ColorSpaces.Srgb)
            return rgbToHsl(c.red, c.green, c.blue).second > 0f
        }

        fun of(color: Color, dark: Boolean): GlassTint? = if (isSupported(color)) GlassTint(color, dark) else null

        fun matrix(color: Color, dark: Boolean): FloatArray {
            val c = color.convert(ColorSpaces.Srgb)
            val t = floatArrayOf(c.red, c.green, c.blue)
            val (h, s, l) = rgbToHsl(t[0], t[1], t[2])
            require(s > 0f) { "gray tints are not supported" }
            val other = hslToRgb(h, (if (dark) DARK_SATURATION else LIGHT_SATURATION) * s,
                (if (dark) DARK_LIGHTNESS else LIGHT_LIGHTNESS) * l)
            val white = if (dark) other else t
            val black = if (dark) t else other
            val lo = LUMA_BLACK
            val hi = if (dark) LUMA_WHITE_DARK else LUMA_WHITE_LIGHT
            val m = FloatArray(12)
            for (row in 0..2) {
                val k = (white[row] - black[row]) / (hi - lo)
                for (col in 0..2) m[row * 4 + col] = k * LUMA[col]
                m[row * 4 + 3] = black[row] - k * lo
            }
            return m
        }

        internal fun rgbToHsl(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
            val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
            val l = (mx + mn) / 2f
            val d = mx - mn
            if (d < GRAY_EPSILON) return Triple(0f, 0f, l)
            val s = d / (if (l > 0.5f) 2f - mx - mn else mx + mn)
            val h = when (mx) {
                r -> (g - b) / d + (if (g < b) 6f else 0f)
                g -> (b - r) / d + 2f
                else -> (r - g) / d + 4f
            }
            return Triple(h / 6f, s, l)
        }

        internal fun hslToRgb(h: Float, s: Float, l: Float): FloatArray {
            if (s == 0f) return floatArrayOf(l, l, l)
            val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
            val p = 2f * l - q
            fun channel(t0: Float): Float {
                val t = t0 - kotlin.math.floor(t0)
                val v = when {
                    t < 1f / 6f -> p + (q - p) * 6f * t
                    t < 1f / 2f -> q
                    t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
                    else -> p
                }
                return v.coerceIn(0f, 1f)
            }
            return floatArrayOf(channel(h + 1f / 3f), channel(h), channel(h - 1f / 3f))
        }
    }
}
