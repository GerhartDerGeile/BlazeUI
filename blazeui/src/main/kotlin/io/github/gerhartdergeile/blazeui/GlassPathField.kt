package io.github.gerhartdergeile.blazeui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.sqrt

internal class GlassPathField internal constructor(
    val bounds: Rect,
    val origin: Offset,
    val widthTexels: Int,
    val heightTexels: Int,
    val stepPx: Float,
    val rangePx: Float,
    internal val texels: IntArray,
) {
    internal val bitmap: androidx.compose.ui.graphics.ImageBitmap by lazy {
        val b = android.graphics.Bitmap.createBitmap(widthTexels, heightTexels, android.graphics.Bitmap.Config.ARGB_8888)
        b.setPixels(texels, 0, widthTexels, 0, 0, widthTexels, heightTexels)
        b.asImageBitmap()
    }

    companion object {
        fun of(path: Path, marginPx: Float, stepPx: Float = 2f): GlassPathField =
            fromPolygons(flatten(path), marginPx, stepPx)

        internal fun flatten(path: Path, tolerancePx: Float = 0.25f): List<FloatArray> {
            val a = path.asAndroidPath().approximate(tolerancePx)
            val contours = mutableListOf<FloatArray>()
            var current = ArrayList<Float>()
            var i = 0
            while (i + 2 < a.size) {
                if (current.isNotEmpty() && i >= 3 && a[i] == a[i - 3]) {
                    if (current.size >= 6) contours += current.toFloatArray()
                    current = ArrayList()
                }
                current.add(a[i + 1]); current.add(a[i + 2])
                i += 3
            }
            if (current.size >= 6) contours += current.toFloatArray()
            return contours
        }

        internal fun fromPolygons(polygons: List<FloatArray>, marginPx: Float, stepPx: Float = 2f): GlassPathField {
            require(polygons.isNotEmpty() && polygons.all { it.size >= 6 && it.size % 2 == 0 }) { "glassEffect: empty outline" }
            var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            for (poly in polygons) for (k in poly.indices step 2) {
                minX = minOf(minX, poly[k]); maxX = maxOf(maxX, poly[k]); minY = minOf(minY, poly[k + 1]); maxY = maxOf(maxY, poly[k + 1])
            }
            val bounds = Rect(minX, minY, maxX, maxY)
            val origin = Offset(minX - marginPx, minY - marginPx)
            val w = kotlin.math.ceil((bounds.width + 2f * marginPx) / stepPx).toInt() + 1
            val h = kotlin.math.ceil((bounds.height + 2f * marginPx) / stepPx).toInt() + 1
            val range = maxOf(minOf(bounds.width, bounds.height) / 2f, marginPx + stepPx) + 2f * stepPx
            val segX0 = ArrayList<Float>(); val segY0 = ArrayList<Float>(); val segX1 = ArrayList<Float>(); val segY1 = ArrayList<Float>()
            for (poly in polygons) {
                val n = poly.size / 2
                for (k in 0 until n) {
                    val j = (k + 1) % n
                    if (poly[2 * k] == poly[2 * j] && poly[2 * k + 1] == poly[2 * j + 1]) continue
                    segX0 += poly[2 * k]; segY0 += poly[2 * k + 1]; segX1 += poly[2 * j]; segY1 += poly[2 * j + 1]
                }
            }
            val ax = segX0.toFloatArray(); val ay = segY0.toFloatArray(); val bx = segX1.toFloatArray(); val by = segY1.toFloatArray()
            val distances = FloatArray(w * h)
            for (ty in 0 until h) {
                val py = origin.y + (ty + 0.5f) * stepPx
                for (tx in 0 until w) {
                    val px = origin.x + (tx + 0.5f) * stepPx
                    var best = Float.MAX_VALUE
                    var inside = false
                    for (s in ax.indices) {
                        val ex = bx[s] - ax[s]; val ey = by[s] - ay[s]
                        val l2 = ex * ex + ey * ey
                        val t = if (l2 > 0f) (((px - ax[s]) * ex + (py - ay[s]) * ey) / l2).coerceIn(0f, 1f) else 0f
                        val qx = px - (ax[s] + t * ex); val qy = py - (ay[s] + t * ey)
                        val d2 = qx * qx + qy * qy
                        if (d2 < best) best = d2
                        if ((ay[s] > py) != (by[s] > py) && px < ax[s] + (py - ay[s]) * ex / ey) inside = !inside
                    }
                    val dist = sqrt(best)
                    distances[ty * w + tx] = if (inside) -dist else dist
                }
            }
            val blurred = blurField(distances, w, h, sigmaTexels = 3f)
            val texels = IntArray(w * h)
            for (ty in 0 until h) {
                val ym = (ty - 1).coerceAtLeast(0); val yp = (ty + 1).coerceAtMost(h - 1)
                for (tx in 0 until w) {
                    val xm = (tx - 1).coerceAtLeast(0); val xp = (tx + 1).coerceAtMost(w - 1)
                    val gx = blurred[ty * w + xp] - blurred[ty * w + xm]
                    val gy = blurred[yp * w + tx] - blurred[ym * w + tx]
                    val l = sqrt(gx * gx + gy * gy)
                    val ux = if (l > 1e-6f) gx / l else 0f
                    val uy = if (l > 1e-6f) gy / l else 1f
                    texels[ty * w + tx] = pack(distances[ty * w + tx], ux, uy, range)
                }
            }
            return GlassPathField(bounds, origin, w, h, stepPx, range, texels)
        }

        private fun blurField(src: FloatArray, w: Int, h: Int, sigmaTexels: Float): FloatArray {
            val radius = kotlin.math.ceil(sigmaTexels * 2.5f).toInt().coerceAtLeast(1)
            val kernel = FloatArray(2 * radius + 1) { k ->
                val x = (k - radius) / sigmaTexels
                kotlin.math.exp(-0.5f * x * x)
            }
            val sum = kernel.sum()
            for (i in kernel.indices) kernel[i] /= sum
            val tmp = FloatArray(w * h)
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    var acc = 0f
                    for (k in -radius..radius) {
                        val sx = (x + k).coerceIn(0, w - 1)
                        acc += src[row + sx] * kernel[k + radius]
                    }
                    tmp[row + x] = acc
                }
            }
            val dst = FloatArray(w * h)
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var acc = 0f
                    for (k in -radius..radius) {
                        val sy = (y + k).coerceIn(0, h - 1)
                        acc += tmp[sy * w + x] * kernel[k + radius]
                    }
                    dst[y * w + x] = acc
                }
            }
            return dst
        }

        internal fun pack(distance: Float, nx: Float, ny: Float, rangePx: Float): Int {
            val v = floor(((distance / (2f * rangePx)) + 0.5f).coerceIn(0f, 1f) * 2047f + 0.5f).toInt()
            val x = if (kotlin.math.abs(nx) < 1e-4f && kotlin.math.abs(ny) < 1e-4f) 1e-4f else nx
            val an = floor((atan2(ny, x) / 6.2831855f + 0.5f) * 4095f + 0.5f).toInt().coerceIn(0, 4095)
            val vh = v / 8; val ah = an / 256
            val vl = (v - vh * 8).let { if (vh % 2 == 1) 7 - it else it }
            val al = (an - ah * 256).let { if (ah % 2 == 1) 255 - it else it }
            val r = vh; val g = ah * 16 + 4 + vl; val b = al
            return (0xff shl 24) or (r shl 16) or (g shl 8) or b
        }

        internal fun unpack(color: Int, rangePx: Float): Pair<Float, Float> {
            val r = (color shr 16) and 0xff; val g = (color shr 8) and 0xff; val b = color and 0xff
            val v = r * 8 + (g % 16 - 4).coerceIn(0, 7).let { if (r % 2 == 1) 7 - it else it }
            val an = (g / 16) * 256 + (if (g / 16 % 2 == 1) 255 - b else b)
            return ((v / 2047f - 0.5f) * 2f * rangePx) to ((an / 4095f - 0.5f) * 6.2831855f)
        }
    }
}
