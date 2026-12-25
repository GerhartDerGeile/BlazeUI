package io.github.gerhartdergeile.blazeui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import java.util.concurrent.ConcurrentHashMap

internal class IosSymbolMetrics(
    val width: Float, val height: Float, val baseline: Float,
    val inkLeft: Float, val inkTop: Float, val inkRight: Float, val inkBottom: Float,
)

internal val iosSymbolMetrics: Map<String, IosSymbolMetrics> = mapOf(
    "arrow.up.arrow.down" to IosSymbolMetrics(23.67f, 19f, 3.33f, 2f, 1.67f, 21.67f, 17.67f),
    "bell" to IosSymbolMetrics(19f, 20f, 4f, 1.67f, 1.67f, 17.33f, 18.67f),
    "bookmark" to IosSymbolMetrics(17.33f, 20.67f, 4.33f, 2.94f, 1.64f, 14.06f, 18.97f),
    "bookmark.fill" to IosSymbolMetrics(17.33f, 20.67f, 4.33f, 2.94f, 1.64f, 14.06f, 18.97f),
    "calendar" to IosSymbolMetrics(20.67f, 18f, 3f, 2f, 1.33f, 18.67f, 16.67f),
    "checkmark" to IosSymbolMetrics(18.33f, 17f, 2.67f, 2f, 1.33f, 16.33f, 15.67f),
    "checkmark.circle.fill" to IosSymbolMetrics(19.67f, 19.67f, 3.67f, 1.33f, 1.33f, 18.33f, 18.33f),
    "chevron.backward" to IosSymbolMetrics(12.67f, 17.33f, 2.67f, 1f, 1.67f, 9f, 16f),
    "chevron.down" to IosSymbolMetrics(18.67f, 11f, -0.33f, 2f, 1.67f, 16.33f, 9.67f),
    "chevron.left" to IosSymbolMetrics(12.67f, 17.33f, 2.67f, 1f, 1.67f, 9f, 16f),
    "chevron.right" to IosSymbolMetrics(12.67f, 17.33f, 2.67f, 3.33f, 1.67f, 11.33f, 16f),
    "chevron.up" to IosSymbolMetrics(18.67f, 11f, -1f, 2f, 1.67f, 16.33f, 9.67f),
    "clock" to IosSymbolMetrics(19.67f, 19.67f, 3.67f, 1.33f, 1.33f, 18.33f, 18.33f),
    "ellipsis" to IosSymbolMetrics(18.33f, 6f, -3f, 1.33f, 1.67f, 16.67f, 4.67f),
    "ellipsis.circle" to IosSymbolMetrics(19.67f, 19.67f, 3.67f, 1.33f, 1.33f, 18.33f, 18.33f),
    "envelope" to IosSymbolMetrics(24.33f, 17f, 2.33f, 2f, 1.33f, 22f, 15.67f),
    "folder" to IosSymbolMetrics(23f, 18f, 3f, 2f, 1.33f, 21f, 16.67f),
    "folder.fill" to IosSymbolMetrics(23f, 18f, 3f, 2f, 1.33f, 21f, 16.67f),
    "gearshape" to IosSymbolMetrics(20.67f, 20.67f, 4.33f, 1.33f, 1.67f, 19f, 19.33f),
    "heart" to IosSymbolMetrics(20.67f, 18f, 3.33f, 2f, 1.33f, 18.33f, 16.67f),
    "heart.fill" to IosSymbolMetrics(20.67f, 18f, 3.33f, 2f, 1.33f, 18.33f, 16.67f),
    "house" to IosSymbolMetrics(24f, 20.33f, 4f, 2f, 1.67f, 21.67f, 19f),
    "info.circle" to IosSymbolMetrics(19.67f, 19.67f, 3.67f, 1.33f, 1.33f, 18.33f, 18.33f),
    "info.circle.fill" to IosSymbolMetrics(19.67f, 19.67f, 3.67f, 1.33f, 1.33f, 18.33f, 18.33f),
    "list.bullet" to IosSymbolMetrics(21f, 15f, 1.33f, 2f, 1.67f, 18.67f, 13.67f),
    "magnifyingglass" to IosSymbolMetrics(20.33f, 19.33f, 3.67f, 2f, 1.67f, 18.33f, 18f),
    "minus" to IosSymbolMetrics(18f, 4.33f, -4f, 2f, 1.67f, 15.67f, 3f),
    "paperplane" to IosSymbolMetrics(21f, 20.33f, 4.67f, 1.33f, 1.67f, 18.67f, 19f),
    "pencil" to IosSymbolMetrics(17.33f, 16f, 2f, 2f, 1.33f, 15.33f, 14.67f),
    "person" to IosSymbolMetrics(18.67f, 18.33f, 3f, 2f, 1.67f, 16.33f, 17f),
    "person.circle" to IosSymbolMetrics(19.67f, 19.67f, 3.67f, 1.33f, 1.33f, 18.33f, 18.33f),
    "person.fill" to IosSymbolMetrics(18f, 17.67f, 2.67f, 2f, 1.33f, 16f, 16.33f),
    "play.fill" to IosSymbolMetrics(15f, 16.67f, 2.33f, 2f, 1.33f, 14.33f, 15.33f),
    "plus" to IosSymbolMetrics(18f, 16.67f, 2.33f, 2f, 1.67f, 15.67f, 15.33f),
    "plus.circle" to IosSymbolMetrics(19.67f, 19.67f, 3.67f, 1.33f, 1.33f, 18.33f, 18.33f),
    "sidebar.left" to IosSymbolMetrics(23.67f, 18f, 3f, 2f, 1.33f, 21.67f, 16.67f),
    "speaker.fill" to IosSymbolMetrics(17f, 17.33f, 2.67f, 2.67f, 1.33f, 12.67f, 16f),
    "speaker.wave.2.fill" to IosSymbolMetrics(24f, 17.33f, 2.67f, 2.67f, 1.33f, 21.33f, 16f),
    "speaker.wave.3.fill" to IosSymbolMetrics(27.67f, 19f, 3.33f, 2.67f, 1.67f, 25f, 17.67f),
    "backward.fill" to IosSymbolMetrics(25f, 15.67f, 1.67f, 0.33f, 1.67f, 23f, 14.33f),
    "forward.fill" to IosSymbolMetrics(25f, 15.67f, 1.67f, 2f, 1.67f, 24.67f, 14.33f),
    "pause.fill" to IosSymbolMetrics(14.33f, 16.67f, 2.33f, 2f, 1.67f, 12f, 15.33f),
    "sparkles" to IosSymbolMetrics(19f, 21.67f, 4f, 1.67f, 1.33f, 17f, 20.33f),
    "square.and.arrow.up" to IosSymbolMetrics(19f, 22.67f, 4f, 2f, 2.67f, 16.67f, 21.33f),
    "square.and.pencil" to IosSymbolMetrics(21f, 20.67f, 3f, 3f, 3f, 19.33f, 19.33f),
    "square.fill" to IosSymbolMetrics(19.33f, 18f, 3f, 2f, 1.33f, 17.33f, 16.67f),
    "star" to IosSymbolMetrics(22f, 20.67f, 3.67f, 1.67f, 1.67f, 20.33f, 19.33f),
    "star.fill" to IosSymbolMetrics(22f, 20.67f, 3.67f, 1.67f, 1.67f, 20.33f, 19.33f),
    "trash" to IosSymbolMetrics(19f, 21.33f, 4f, 1.33f, 1.67f, 17.33f, 20f),
    "trash.fill" to IosSymbolMetrics(19f, 21.33f, 4f, 1.33f, 1.67f, 17.33f, 20f),
    "xmark" to IosSymbolMetrics(17.33f, 16f, 2f, 1.96f, 1.31f, 15.04f, 14.39f),
    "xmark.circle" to IosSymbolMetrics(19.67f, 19.67f, 3.67f, 1.33f, 1.33f, 18.33f, 18.33f),
    "airplane" to IosSymbolMetrics(21f, 19.67f, 3.33f, 2f, 1.33f, 20.67f, 18.33f),
    "wifi" to IosSymbolMetrics(22.33f, 16.67f, 3.33f, 1.67f, 1.67f, 20.34f, 15.34f),
    "cellularbars" to IosSymbolMetrics(25.33f, 17.33f, 3.33f, 2f, 1.67f, 23f, 16f),
    "sun.max.fill" to IosSymbolMetrics(20.67f, 20.67f, 3.33f, 1.33f, 1.33f, 19.33f, 19.33f),
    "circle.righthalf.filled.inverse" to IosSymbolMetrics(19.67f, 19.67f, 3.67f, 1.33f, 1.33f, 18.33f, 18.33f),
    "music.note" to IosSymbolMetrics(14.33f, 19.67f, 4f, 2f, 1.67f, 12f, 18.33f),
    "antenna.radiowaves.left.and.right" to IosSymbolMetrics(20.33f, 18.33f, 3f, 1.33f, 1.67f, 19f, 17f),
    "alarm" to IosSymbolMetrics(18.67f, 20f, 3.33f, 1.33f, 1.33f, 17.33f, 18.67f),
    "mic" to IosSymbolMetrics(16.67f, 20.67f, 4f, 3.3f, 1.5f, 13.37f, 19.17f),
    "stopwatch" to IosSymbolMetrics(19.67f, 21.33f, 3.67f, 1.33f, 1.33f, 18.33f, 20f),
    "personalhotspot" to IosSymbolMetrics(23.33f, 16.33f, 2f, 1.33f, 1.33f, 21.67f, 15f),
    "personalhotspot.slash" to IosSymbolMetrics(23.33f, 21.67f, 4.67f, 1.33f, 2.67f, 21.67f, 19.33f),
    "flashlight.off.fill" to IosSymbolMetrics(12.33f, 22.33f, 5f, 2f, 1.33f, 10f, 21f),
    "flashlight.on.fill" to IosSymbolMetrics(12.33f, 22.33f, 5f, 2f, 1.33f, 10f, 21f),
    "timer" to IosSymbolMetrics(19.67f, 19.67f, 3.67f, 1.33f, 1.33f, 18.33f, 18.33f),
    "camera.fill" to IosSymbolMetrics(24.67f, 18.67f, 3f, 2f, 1.67f, 22.33f, 17.33f),
    "record.circle" to IosSymbolMetrics(19.67f, 19.67f, 3.67f, 1.33f, 1.33f, 18.33f, 18.33f),
    "wifi.slash" to IosSymbolMetrics(22.33f, 20.33f, 2.67f, 2f, 2.67f, 20.33f, 18.33f),
    "moon.fill" to IosSymbolMetrics(19.67f, 19.67f, 3.33f, 1.33f, 1.67f, 18f, 18.34f),
    "lock.rotation" to IosSymbolMetrics(20.33f, 19.67f, 3.33f, 1.33f, 1.33f, 20f, 18.33f),
    "lock.open.rotation" to IosSymbolMetrics(20.33f, 19.67f, 3.33f, 1.33f, 1.33f, 20f, 18.33f),
    "battery.25percent" to IosSymbolMetrics(28.67f, 14f, 3.33f, 2f, 1.33f, 26.67f, 12.66f),
    "qrcode.viewfinder" to IosSymbolMetrics(20.33f, 19f, 3.33f, 2f, 1.33f, 18.33f, 17.66f),
    "network" to IosSymbolMetrics(19.67f, 19.67f, 3.33f, 1.33f, 1.33f, 18.33f, 18.33f),
    "audio.output" to IosSymbolMetrics(19.67f, 19.67f, 3.33f, 1.33f, 1.67f, 18.33f, 18.34f),
    "power" to IosSymbolMetrics(19.67f, 20.33f, 3.33f, 1.33f, 1.67f, 18.33f, 19f),
)

internal val BlazeSymbol.iosDrawingMetrics: IosSymbolMetrics?
    get() = if (drawing != null) systemName?.let { iosSymbolMetrics[it] } else null

private val drawingInk = ConcurrentHashMap<ImageVector, Rect>()

internal fun ImageVector.inkBounds(): Rect = drawingInk.getOrPut(this) {
    fun bounds(node: VectorNode): Rect? = when (node) {
        is VectorGroup -> node.mapNotNull { bounds(it) }.reduceOrNull { a, b ->
            Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))
        }
        is VectorPath -> node.pathData.toPath().getBounds().let {
            if (node.stroke != null && node.strokeLineWidth > 0f) it.inflate(node.strokeLineWidth / 2f) else it
        }
    }
    bounds(root) ?: Rect(0f, 0f, viewportWidth, viewportHeight)
}

internal fun DrawScope.drawInIosInk(drawing: ImageVector, metrics: IosSymbolMetrics, scale: Float, color: Color) {
    val ink = drawing.inkBounds()
    val k = density * scale
    val w = (metrics.inkRight - metrics.inkLeft) * k
    val h = (metrics.inkBottom - metrics.inkTop) * k
    val s = minOf(w / ink.width.coerceAtLeast(1e-3f), h / ink.height.coerceAtLeast(1e-3f))
    val cx = (metrics.inkLeft + metrics.inkRight) / 2f * k
    val cy = (metrics.inkTop + metrics.inkBottom) / 2f * k
    translate(cx - ink.center.x * s, cy - ink.center.y * s) {
        withTransform({ scale(s, s, pivot = Offset.Zero) }) { drawVectorNode(drawing.root, color) }
    }
}
