package io.github.gerhartdergeile.blazeui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal object GlassSymbolDrawings {
    private const val STROKE = 1.8f

    private fun symbol(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()

    private fun ImageVector.Builder.line(block: PathBuilder.() -> Unit) = path(
        fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = STROKE,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block,
    )

    private fun ImageVector.Builder.solid(block: PathBuilder.() -> Unit) = path(fill = SolidColor(Color.Black), pathBuilder = block)

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcToRelative(r, r, 0f, true, false, 2 * r, 0f)
        arcToRelative(r, r, 0f, true, false, -2 * r, 0f)
        close()
    }

    private fun PathBuilder.polygon(points: List<Pair<Float, Float>>) {
        points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }
        close()
    }

    private fun starPoints(cx: Float, cy: Float, outer: Float, inner: Float) = (0 until 10).map { i ->
        val r = if (i % 2 == 0) outer else inner
        val a = -PI / 2 + i * PI / 5
        (cx + r * cos(a)).toFloat() to (cy + r * sin(a)).toFloat()
    }

    private fun heart(b: PathBuilder) = b.apply {
        moveTo(12f, 20.5f)
        curveTo(12f, 20.5f, 3f, 15f, 3f, 9f)
        curveTo(3f, 6f, 5.2f, 4f, 7.8f, 4f)
        curveTo(9.6f, 4f, 11.1f, 5f, 12f, 6.5f)
        curveTo(12.9f, 5f, 14.4f, 4f, 16.2f, 4f)
        curveTo(18.8f, 4f, 21f, 6f, 21f, 9f)
        curveTo(21f, 15f, 12f, 20.5f, 12f, 20.5f)
        close()
    }

    val Plus = symbol("plus") { line { moveTo(12f, 4.5f); lineTo(12f, 19.5f); moveTo(4.5f, 12f); lineTo(19.5f, 12f) } }
    val Minus = symbol("minus") { line { moveTo(4.5f, 12f); lineTo(19.5f, 12f) } }
    val Checkmark = symbol("checkmark") { line { moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 6.5f) } }
    val ChevronLeft = symbol("chevron.left") { line { moveTo(15f, 4.5f); lineTo(7.5f, 12f); lineTo(15f, 19.5f) } }
    val ChevronRight = symbol("chevron.right") { line { moveTo(9f, 4.5f); lineTo(16.5f, 12f); lineTo(9f, 19.5f) } }
    val ChevronUp = symbol("chevron.up") { line { moveTo(4.5f, 15.5f); lineTo(12f, 8f); lineTo(19.5f, 15.5f) } }
    val ChevronDown = symbol("chevron.down") { line { moveTo(4.5f, 8.5f); lineTo(12f, 16f); lineTo(19.5f, 8.5f) } }

    val InfoCircle = symbol("info.circle") {
        line { circle(12f, 12f, 9f); moveTo(12f, 11f); lineTo(12f, 16.5f) }
        solid { circle(12f, 7.7f, 1.2f) }
    }
    val PlusCircle = symbol("plus.circle") {
        line { circle(12f, 12f, 9f); moveTo(12f, 7.5f); lineTo(12f, 16.5f); moveTo(7.5f, 12f); lineTo(16.5f, 12f) }
    }
    val XMarkCircle = symbol("xmark.circle") {
        line { circle(12f, 12f, 9f); moveTo(8.8f, 8.8f); lineTo(15.2f, 15.2f); moveTo(15.2f, 8.8f); lineTo(8.8f, 15.2f) }
    }
    val Ellipsis = symbol("ellipsis") { solid { circle(5f, 12f, 1.8f); circle(12f, 12f, 1.8f); circle(19f, 12f, 1.8f) } }
    val EllipsisCircle = symbol("ellipsis.circle") {
        line { circle(12f, 12f, 9f) }
        solid { circle(7.8f, 12f, 1.3f); circle(12f, 12f, 1.3f); circle(16.2f, 12f, 1.3f) }
    }

    val Trash = symbol("trash") {
        line {
            moveTo(4f, 6.5f); lineTo(20f, 6.5f)
            moveTo(9.5f, 6.5f); lineTo(9.5f, 4.5f); lineTo(14.5f, 4.5f); lineTo(14.5f, 6.5f)
            moveTo(6f, 6.5f); lineTo(7f, 19.3f); quadTo(7.1f, 20.5f, 8.3f, 20.5f); lineTo(15.7f, 20.5f)
            quadTo(16.9f, 20.5f, 17f, 19.3f); lineTo(18f, 6.5f)
            moveTo(10f, 10f); lineTo(10f, 17f); moveTo(14f, 10f); lineTo(14f, 17f)
        }
    }
    val TrashFill = symbol("trash.fill") {
        line { moveTo(9.6f, 4.6f); lineTo(9.6f, 3.6f); quadTo(9.6f, 2.9f, 10.3f, 2.9f); lineTo(13.7f, 2.9f)
            quadTo(14.4f, 2.9f, 14.4f, 3.6f); lineTo(14.4f, 4.6f) }
        solid { moveTo(4.4f, 4.8f); lineTo(19.6f, 4.8f); quadTo(20.5f, 4.8f, 20.5f, 5.7f); quadTo(20.5f, 6.6f, 19.6f, 6.6f)
            lineTo(4.4f, 6.6f); quadTo(3.5f, 6.6f, 3.5f, 5.7f); quadTo(3.5f, 4.8f, 4.4f, 4.8f); close() }
        path(fill = SolidColor(Color.Black), pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd) {
            moveTo(5.3f, 7.7f); lineTo(18.7f, 7.7f); lineTo(17.6f, 20.1f); quadTo(17.5f, 21.7f, 15.9f, 21.7f)
            lineTo(8.1f, 21.7f); quadTo(6.5f, 21.7f, 6.4f, 20.1f); close()
            for (x in listOf(8.75f, 11.45f, 14.15f)) { moveTo(x, 10.2f); lineTo(x + 1.1f, 10.2f); lineTo(x + 1.1f, 19.2f)
                lineTo(x, 19.2f); close() }
        }
    }
    val SquareAndPencil = symbol("square.and.pencil") {
        line {
            moveTo(11f, 4.5f); lineTo(6.5f, 4.5f); quadTo(4.5f, 4.5f, 4.5f, 6.5f); lineTo(4.5f, 17.5f)
            quadTo(4.5f, 19.5f, 6.5f, 19.5f); lineTo(17.5f, 19.5f); quadTo(19.5f, 19.5f, 19.5f, 17.5f); lineTo(19.5f, 13f)
            moveTo(18f, 3.5f); lineTo(20.5f, 6f); lineTo(12.5f, 14f); lineTo(9.5f, 14.5f); lineTo(10f, 11.5f); close()
        }
    }
    val Pencil = symbol("pencil") {
        line {
            moveTo(16.5f, 4f); lineTo(20f, 7.5f); lineTo(8.5f, 19f); lineTo(4f, 20f); lineTo(5f, 15.5f); close()
            moveTo(14.5f, 6f); lineTo(18f, 9.5f)
        }
    }
    val ArrowLeft = symbol("arrow.left") { line { moveTo(19.5f, 12f); lineTo(6.5f, 12f); moveTo(12f, 5.5f); lineTo(5.5f, 12f); lineTo(12f, 18.5f) } }
    val ArrowRight = symbol("arrow.right") { line { moveTo(4.5f, 12f); lineTo(17.5f, 12f); moveTo(12f, 5.5f); lineTo(18.5f, 12f); lineTo(12f, 18.5f) } }
    val ArrowUp = symbol("arrow.up") { line { moveTo(12f, 19.5f); lineTo(12f, 6.5f); moveTo(5.5f, 12f); lineTo(12f, 5.5f); lineTo(18.5f, 12f) } }
    val ArrowUpArrowDown = symbol("arrow.up.arrow.down") {
        line {
            moveTo(6.21f, 20.8f); lineTo(6.21f, 3.19f); moveTo(1.05f, 8.35f); lineTo(6.21f, 3.19f); lineTo(11.37f, 8.35f)
            moveTo(17.82f, 3.19f); lineTo(17.82f, 20.8f); moveTo(12.66f, 15.64f); lineTo(17.82f, 20.8f); lineTo(22.98f, 15.64f)
        }
    }
    val Gearshape = symbol("gearshape") {
        line {
            val pts = ArrayList<Pair<Float, Float>>()
            for (t in 0 until 8) {
                val base = t * PI / 4
                for ((da, r) in listOf(-0.30 to 7.4f, -0.17 to 9.5f, 0.17 to 9.5f, 0.30 to 7.4f)) {
                    val a = base + da
                    pts += (12f + r * cos(a)).toFloat() to (12f + r * sin(a)).toFloat()
                }
            }
            polygon(pts)
            circle(12f, 12f, 3f)
        }
    }
    val Heart = symbol("heart") { line { heart(this) } }
    val HeartFill = symbol("heart.fill") { solid { heart(this) } }
    val StarFill = symbol("star.fill") { solid { polygon(starPoints(12f, 12.6f, 9.5f, 4.1f)) } }
    val BookmarkFill = symbol("bookmark.fill") { solid { moveTo(6.1f, 3.1f); lineTo(17.9f, 3.1f); lineTo(17.9f, 21.8f); lineTo(12f, 17.4f); lineTo(6.1f, 21.8f); close() } }
    val FolderFill = symbol("folder.fill") {
        solid {
            moveTo(2.6f, 7f); quadTo(2.6f, 4.1f, 5.5f, 4.1f); lineTo(9.9f, 4.1f); lineTo(11.9f, 6.1f); lineTo(18.5f, 6.1f)
            quadTo(21.4f, 6.1f, 21.4f, 9f); lineTo(21.4f, 17.5f); quadTo(21.4f, 20.4f, 18.5f, 20.4f); lineTo(5.5f, 20.4f)
            quadTo(2.6f, 20.4f, 2.6f, 17.5f); close()
        }
    }
    val PersonFill = symbol("person.fill") {
        solid {
            circle(12f, 8f, 4.9f)
            moveTo(3.6f, 21.4f); curveTo(3.6f, 16f, 7.4f, 13.1f, 12f, 13.1f); curveTo(16.6f, 13.1f, 20.4f, 16f, 20.4f, 21.4f); close()
        }
    }
    val Person = symbol("person") {
        line {
            circle(12f, 8f, 4f)
            moveTo(4.5f, 20.5f); curveTo(4.5f, 16.5f, 7.8f, 14f, 12f, 14f); curveTo(16.2f, 14f, 19.5f, 16.5f, 19.5f, 20.5f); close()
        }
    }
    val PersonCircle = symbol("person.circle") {
        line {
            circle(12f, 12f, 9.5f)
            circle(12f, 9.5f, 3.2f)
            moveTo(6.3f, 18.4f); curveTo(7.6f, 16f, 9.6f, 14.8f, 12f, 14.8f); curveTo(14.4f, 14.8f, 16.4f, 16f, 17.7f, 18.4f)
        }
    }
    val Folder = symbol("folder") {
        line {
            moveTo(3.5f, 7f); quadTo(3.5f, 5f, 5.5f, 5f); lineTo(9.5f, 5f); lineTo(11.5f, 7f); lineTo(18.5f, 7f)
            quadTo(20.5f, 7f, 20.5f, 9f); lineTo(20.5f, 17.5f); quadTo(20.5f, 19.5f, 18.5f, 19.5f); lineTo(5.5f, 19.5f)
            quadTo(3.5f, 19.5f, 3.5f, 17.5f); close()
            moveTo(3.5f, 9.5f); lineTo(20.5f, 9.5f)
        }
    }
    val Bell = symbol("bell") {
        line {
            moveTo(6f, 16.5f); lineTo(6f, 11f); curveTo(6f, 7.5f, 8.6f, 5f, 12f, 5f); curveTo(15.4f, 5f, 18f, 7.5f, 18f, 11f)
            lineTo(18f, 16.5f); lineTo(19.5f, 18f); lineTo(4.5f, 18f); close()
            moveTo(10f, 20.5f); quadTo(12f, 22f, 14f, 20.5f)
            moveTo(12f, 3f); lineTo(12f, 5f)
        }
    }
    val House = symbol("house") {
        line {
            moveTo(3.5f, 11.5f); lineTo(12f, 4f); lineTo(20.5f, 11.5f)
            moveTo(6f, 9.5f); lineTo(6f, 20f); lineTo(18f, 20f); lineTo(18f, 9.5f)
            moveTo(10f, 20f); lineTo(10f, 14.5f); lineTo(14f, 14.5f); lineTo(14f, 20f)
        }
    }
    val Calendar = symbol("calendar") {
        line {
            moveTo(5.5f, 5.5f); lineTo(18.5f, 5.5f); quadTo(20.5f, 5.5f, 20.5f, 7.5f); lineTo(20.5f, 18.5f)
            quadTo(20.5f, 20.5f, 18.5f, 20.5f); lineTo(5.5f, 20.5f); quadTo(3.5f, 20.5f, 3.5f, 18.5f); lineTo(3.5f, 7.5f)
            quadTo(3.5f, 5.5f, 5.5f, 5.5f); close()
            moveTo(3.5f, 9.5f); lineTo(20.5f, 9.5f)
            moveTo(8f, 3.5f); lineTo(8f, 7f); moveTo(16f, 3.5f); lineTo(16f, 7f)
        }
    }
    val Clock = symbol("clock") { line { circle(12f, 12f, 9f); moveTo(12f, 7f); lineTo(12f, 12f); lineTo(15.5f, 14f) } }
    val Bookmark = symbol("bookmark") { line { moveTo(7f, 4f); lineTo(17f, 4f); lineTo(17f, 20.5f); lineTo(12f, 16.5f); lineTo(7f, 20.5f); close() } }
    val PaperPlane = symbol("paperplane") {
        line { moveTo(3.5f, 11f); lineTo(20.5f, 4f); lineTo(14f, 20.5f); lineTo(11f, 13f); close(); moveTo(11f, 13f); lineTo(20.5f, 4f) }
    }
    val Envelope = symbol("envelope") {
        line {
            moveTo(5f, 6f); lineTo(19f, 6f); quadTo(20.5f, 6f, 20.5f, 7.5f); lineTo(20.5f, 16.5f); quadTo(20.5f, 18f, 19f, 18f)
            lineTo(5f, 18f); quadTo(3.5f, 18f, 3.5f, 16.5f); lineTo(3.5f, 7.5f); quadTo(3.5f, 6f, 5f, 6f); close()
            moveTo(4f, 6.8f); lineTo(12f, 13f); lineTo(20f, 6.8f)
        }
    }

    private const val SPEAKER_X = 1f
    private const val SPEAKER_W = 9.8f
    private const val WAVE_STROKE = 1.4f

    private fun ImageVector.Builder.speaker(waves: Int) {
        solid {
            val x = SPEAKER_X
            moveTo(x + 1f, 8.65f); lineTo(x + 4.4f, 8.65f); lineTo(x + 8.9f, 4.75f)
            quadTo(x + SPEAKER_W, 4.45f, x + SPEAKER_W, 5.3f); lineTo(x + SPEAKER_W, 18.7f)
            quadTo(x + SPEAKER_W, 19.55f, x + 8.9f, 19.25f); lineTo(x + 4.4f, 15.35f); lineTo(x + 1f, 15.35f)
            quadTo(x, 15.35f, x, 14.35f); lineTo(x, 9.65f); quadTo(x, 8.65f, x + 1f, 8.65f); close()
        }
        if (waves == 0) return
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = WAVE_STROKE, strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round) {
            val cx = SPEAKER_X + SPEAKER_W
            listOf(4.9f, 7.8f, 11f).take(waves).forEach { r ->
                for (i in 0..24) {
                    val a = (-PI / 4 + i * (PI / 2) / 24)
                    val px = cx + r * cos(a).toFloat(); val py = 12f + r * sin(a).toFloat()
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
            }
        }
    }

    val SpeakerFill = symbol("speaker.fill") { speaker(0) }
    val SpeakerWave2Fill = symbol("speaker.wave.2.fill") { speaker(2) }
    val SpeakerWave3Fill = symbol("speaker.wave.3.fill") { speaker(3) }

    private fun ImageVector.Builder.doubleTriangle(pointsRight: Boolean) = solid {
        val top = 12f - 12.67f / 2f; val bottom = 12f + 12.67f / 2f; val w = 11.33f; val left = 12f - w
        for (base in listOf(left, left + w)) {
            val tip = base + w
            if (pointsRight) polygon(listOf(base to top, tip to 12f, base to bottom))
            else polygon(listOf(24f - base to top, 24f - tip to 12f, 24f - base to bottom))
        }
    }

    val ForwardFill = symbol("forward.fill") { doubleTriangle(pointsRight = true) }
    val BackwardFill = symbol("backward.fill") { doubleTriangle(pointsRight = false) }
    val PauseFill = symbol("pause.fill") {
        solid {
            val top = 12f - 13.67f / 2f; val bottom = 12f + 13.67f / 2f
            for (x in listOf(7f, 13f)) polygon(listOf(x to top, x + 4f to top, x + 4f to bottom, x to bottom))
        }
    }

    private const val LIGHT = 0.5f

    private fun ImageVector.Builder.stroke(width: Float, alpha: Float = 1f, cap: StrokeCap = StrokeCap.Round, block: PathBuilder.() -> Unit) =
        path(fill = null, stroke = SolidColor(Color.Black), strokeAlpha = alpha, strokeLineWidth = width, strokeLineCap = cap,
            strokeLineJoin = StrokeJoin.Round, pathBuilder = block)

    private fun PathBuilder.arc(cx: Float, cy: Float, r: Float, from: Float, to: Float, start: Boolean = true) {
        for (i in 0..32) {
            val a = (from + (to - from) * i / 32) * PI / 180
            val x = cx + r * cos(a).toFloat(); val y = cy + r * sin(a).toFloat()
            if (i == 0 && start) moveTo(x, y) else lineTo(x, y)
        }
    }

    val Airplane = symbol("airplane") {
        solid {
            moveTo(21.6f, 12f); lineTo(20.9f, 13.1f); lineTo(19.2f, 13.6f); lineTo(14.6f, 13.6f); lineTo(9.9f, 20.5f); lineTo(8f, 20.5f)
            lineTo(10.4f, 13.6f); lineTo(6.4f, 13.4f); lineTo(4.6f, 15.8f); lineTo(3f, 15.8f); lineTo(4f, 12f)
            lineTo(3f, 8.2f); lineTo(4.6f, 8.2f); lineTo(6.4f, 10.6f); lineTo(10.4f, 10.4f); lineTo(8f, 3.5f); lineTo(9.9f, 3.5f)
            lineTo(14.6f, 10.4f); lineTo(19.2f, 10.4f); lineTo(20.9f, 10.9f); close()
        }
    }

    const val UNLIT = 0.3f

    private fun wifiOf(lit: Int) = symbol("wifi") {
        val cy = 18.8f; fun alpha(part: Int) = if (part < lit) 1f else UNLIT
        stroke(2.6f, alpha(2)) { arc(12f, cy, 11.6f, -133f, -47f) }
        stroke(2.6f, alpha(1)) { arc(12f, cy, 7.1f, -133f, -47f) }
        path(fill = SolidColor(Color.Black), fillAlpha = alpha(0)) { moveTo(12f, cy + 0.4f); arc(12f, cy, 3.8f, -135f, -45f, start = false); close() }
    }
    val Wifi = wifiOf(3)
    private val wifis by lazy { List(4) { if (it == 3) Wifi else wifiOf(it) } }
    fun wifi(value: Float) = wifis[lit(value, 3)]

    private fun cellularbarsOf(lit: Int) = symbol("cellularbars") {
        for (i in 0..3) {
            val x = 1.9f + i * 5.8f; val top = 15.4f - i * 3.2f
            stroke(3.8f, if (i < lit) 1f else UNLIT) { moveTo(x + 1.5f, top + 1.9f); lineTo(x + 1.5f, 18.2f) }
        }
    }
    val Cellularbars = cellularbarsOf(4)
    private val cellulars by lazy { List(5) { if (it == 4) Cellularbars else cellularbarsOf(it) } }
    fun cellularbars(value: Float) = cellulars[lit(value, 4)]

    fun lit(value: Float, parts: Int) = kotlin.math.ceil(value.coerceIn(0f, 1f) * parts - 1e-4f).toInt()

    val SunMaxFill = symbol("sun.max.fill") {
        solid { arc(12f, 12f, 5f, 0f, 360f); close() }
        for (i in 0 until 8) stroke(1.8f, LIGHT) {
            val a = i * PI / 4; val c = cos(a).toFloat(); val s = sin(a).toFloat()
            moveTo(12f + 8f * c, 12f + 8f * s); lineTo(12f + 10.4f * c, 12f + 10.4f * s)
        }
    }

    val MoonFill = symbol("moon.fill") {
        solid { arc(12f, 12f, 9f, 40f, 257f); arc(16.4f, 7.6f, 7.2f, 206f, 64f, start = false); close() }
    }

    private fun ImageVector.Builder.lock(open: Boolean) {
        stroke(1.9f, LIGHT) { arc(12f, 12f, 9.2f, 50f, 330f) }
        path(fill = SolidColor(Color.Black), fillAlpha = LIGHT) { moveTo(17.6f, 9.9f); lineTo(24f, 9.9f); lineTo(20.8f, 14.3f); close() }
        solid { moveTo(8.3f, 11.6f); lineTo(15.7f, 11.6f); lineTo(15.7f, 16.4f); lineTo(8.3f, 16.4f); close() }
        stroke(1.5f, cap = StrokeCap.Butt) {
            if (open) { moveTo(9.3f, 11.8f); lineTo(9.3f, 9.6f); arc(11.4f, 9.3f, 2.1f, 180f, 360f, start = false); lineTo(13.5f, 10.4f) }
            else { moveTo(9.7f, 11.8f); lineTo(9.7f, 9.6f); arc(12f, 9.3f, 2.3f, 180f, 360f, start = false); lineTo(14.3f, 11.8f) }
        }
    }
    val LockRotation = symbol("lock.rotation") { lock(open = false) }
    val LockOpenRotation = symbol("lock.open.rotation") { lock(open = true) }

    val Battery25Percent = symbol("battery.25percent") {
        stroke(1.6f, LIGHT) {
            moveTo(3.8f, 7.2f); lineTo(18.6f, 7.2f); arc(18.6f, 9.4f, 2.2f, -90f, 0f, start = false); arc(18.6f, 14.6f, 2.2f, 0f, 90f, start = false)
            arc(3.8f, 14.6f, 2.2f, 90f, 180f, start = false); arc(3.8f, 9.4f, 2.2f, 180f, 270f, start = false); close()
        }
        path(fill = SolidColor(Color.Black), fillAlpha = LIGHT) { moveTo(22.5f, 10f); arc(22.3f, 12f, 1.7f, -70f, 70f, start = false); close() }
        solid { moveTo(3.4f, 9f); lineTo(7f, 9f); lineTo(7f, 15f); lineTo(3.4f, 15f); close() }
    }

    val QrcodeViewfinder = symbol("qrcode.viewfinder") {
        stroke(2f, LIGHT) {
            for ((x, y) in listOf(3f to 3f, 21f to 3f, 21f to 21f, 3f to 21f)) {
                val dx = if (x < 12f) 1f else -1f; val dy = if (y < 12f) 1f else -1f
                moveTo(x + dx * 5f, y); lineTo(x + dx * 2f, y); lineTo(x + dx * 0.6f, y + dy * 0.6f); lineTo(x, y + dy * 2f); lineTo(x, y + dy * 5f)
            }
        }
        for ((x, y) in listOf(9.5f to 9.5f, 14.5f to 9.5f, 9.5f to 14.5f)) {
            stroke(1f) { moveTo(x - 1.55f, y - 1.55f); lineTo(x + 1.55f, y - 1.55f); lineTo(x + 1.55f, y + 1.55f); lineTo(x - 1.55f, y + 1.55f); close() }
            solid { moveTo(x - .55f, y - .55f); lineTo(x + .55f, y - .55f); lineTo(x + .55f, y + .55f); lineTo(x - .55f, y + .55f); close() }
        }
        for ((x, y) in listOf(13.1f to 13.1f, 15.9f to 13.1f, 14.5f to 14.5f, 13.1f to 15.9f, 15.9f to 15.9f))
            solid { moveTo(x - .55f, y - .55f); lineTo(x + .55f, y - .55f); lineTo(x + .55f, y + .55f); lineTo(x - .55f, y + .55f); close() }
    }

    val Network = symbol("network") {
        stroke(1.5f) { arc(12f, 12f, 9.2f, 0f, 360f); close() }
        stroke(1.2f) { for (i in 0..32) { val a = i * 2 * PI / 32; val x = 12f + 4.2f * cos(a).toFloat(); val y = 12f + 9.2f * sin(a).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) } }
        stroke(1.2f) { moveTo(12f, 2.8f); lineTo(12f, 21.2f); moveTo(2.8f, 12f); lineTo(21.2f, 12f); moveTo(4.4f, 7.2f); lineTo(19.6f, 7.2f); moveTo(4.4f, 16.8f); lineTo(19.6f, 16.8f) }
    }

    val AudioOutput = symbol("audio.output") {
        for (r in listOf(3.6f, 6.4f, 9.2f)) stroke(1.5f) { arc(12f, 11.4f, r, 135f, 405f) }
        solid { moveTo(12f, 12.6f); lineTo(18f, 20.8f); lineTo(6f, 20.8f); close() }
    }

    val Power = symbol("power") {
        stroke(STROKE) { arc(12f, 12.8f, 8.6f, -56f, 236f) }
        stroke(STROKE) { moveTo(12f, 3.2f); lineTo(12f, 12f) }
    }

    val CircleRighthalfFilledInverse = symbol("circle.righthalf.filled.inverse") {
        stroke(1.6f) { arc(12f, 12f, 9.2f, 0f, 360f); close() }
        solid { moveTo(12f, 2f); arc(12f, 12f, 10f, -90f, 90f, start = false); lineTo(12f, 15.9f); arc(12f, 12f, 3.9f, 90f, -90f, start = false); close() }
        solid { moveTo(12f, 8.1f); arc(12f, 12f, 3.9f, 270f, 90f, start = false); close() }
    }

    internal const val FLASHLIGHT_OFF = 13.93f
    internal const val FLASHLIGHT_ON = 11.27f
    internal const val FLASHLIGHT_KNOB = 0.95f

    private fun ImageVector.Builder.flashlightBody() =
        path(fill = SolidColor(Color.Black), pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd) {
            moveTo(8.3f, 2f); lineTo(15.7f, 2f); quadTo(16.14f, 2f, 16.14f, 2.45f); lineTo(16.14f, 4.02f); lineTo(7.86f, 4.02f); lineTo(7.86f, 2.45f); quadTo(7.86f, 2f, 8.3f, 2f); close()
            moveTo(7.86f, 5.14f); lineTo(16.14f, 5.14f); lineTo(16.14f, 6.3f); quadTo(16.1f, 7.7f, 14.5f, 9.33f); lineTo(14.5f, 21f); quadTo(14.5f, 22f, 13.5f, 22f)
            lineTo(10.5f, 22f); quadTo(9.5f, 22f, 9.5f, 21f); lineTo(9.5f, 9.33f); quadTo(7.9f, 7.7f, 7.86f, 6.3f); close()
            arc(12f, 11.31f, 1.53f, 180f, 360f); arc(12f, 13.9f, 1.53f, 0f, 180f, start = false); close()
        }

    internal val FlashlightBody = symbol("flashlight") { flashlightBody() }

    private fun flashlight(name: String, knob: Float) = symbol(name) {
        flashlightBody()
        solid { arc(12f, knob, FLASHLIGHT_KNOB, 0f, 360f); close() }
    }

    val FlashlightOffFill = flashlight("flashlight.off.fill", FLASHLIGHT_OFF)
    val FlashlightOnFill = flashlight("flashlight.on.fill", FLASHLIGHT_ON)

    val Timer = symbol("timer") {
        stroke(1.7f, LIGHT) { arc(12f, 12f, 9.1f, -60f, 235f) }
        solid { moveTo(6.4f, 6.4f); lineTo(13.2f, 10.8f); arc(12f, 12f, 1.7f, -45f, 135f, start = false); close() }
    }

    val CameraFill = symbol("camera.fill") {
        path(fill = SolidColor(Color.Black), pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd) {
            moveTo(4f, 6.6f); lineTo(7.2f, 6.6f); lineTo(8.6f, 4.3f); lineTo(15.4f, 4.3f); lineTo(16.8f, 6.6f); lineTo(20f, 6.6f); quadTo(22.3f, 6.6f, 22.3f, 8.9f)
            lineTo(22.3f, 17f); quadTo(22.3f, 19.4f, 20f, 19.4f); lineTo(4f, 19.4f); quadTo(1.7f, 19.4f, 1.7f, 17f); lineTo(1.7f, 8.9f); quadTo(1.7f, 6.6f, 4f, 6.6f); close()
            arc(12f, 12.7f, 4.7f, 0f, 360f); close()
        }
        solid { arc(12f, 12.7f, 3.4f, 0f, 360f); close() }
    }

    internal const val RECORD_RING = 8.93f
    internal const val RECORD_STROKE = 1.91f
    internal const val RECORD_DOT = 3.75f

    val RecordCircle = symbol("record.circle") {
        stroke(RECORD_STROKE, LIGHT) { arc(12f, 12f, RECORD_RING, 0f, 360f); close() }
        solid { arc(12f, 12f, RECORD_DOT, 0f, 360f); close() }
    }

    val WifiSlash = symbol("wifi.slash") {
        val cy = 18.8f
        stroke(2.4f) { arc(12f, cy, 11.6f, -133f, -108f) }; stroke(2.4f) { arc(12f, cy, 11.6f, -88f, -47f) }
        stroke(2.4f) { arc(12f, cy, 7.1f, -133f, -112f) }; stroke(2.4f) { arc(12f, cy, 7.1f, -72f, -47f) }
        solid { moveTo(12f, cy + 0.4f); arc(12f, cy, 3.8f, -135f, -45f, start = false); close() }
        stroke(1.6f) { moveTo(4.4f, 3.9f); lineTo(19.6f, 19.4f) }
    }

    val MusicNote = symbol("music.note") {
        path(fill = SolidColor(Color.Black)) { ellipse(8.4f, 18.2f, 3.6f, 2.9f); close() }
        solid { moveTo(10.4f, 4.2f); lineTo(18.4f, 2.2f); lineTo(18.4f, 6.6f); lineTo(12f, 8.2f); lineTo(12f, 18.2f); lineTo(10.4f, 18.2f); close() }
    }
    private fun PathBuilder.ellipse(cx: Float, cy: Float, rx: Float, ry: Float) {
        for (i in 0..32) { val a = i * 2 * PI / 32; val x = cx + rx * cos(a).toFloat(); val y = cy + ry * sin(a).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) }
    }

    val AntennaRadiowavesLeftAndRight = symbol("antenna.radiowaves.left.and.right") {
        solid { arc(12f, 9.6f, 2f, 0f, 360f); close() }
        stroke(1.7f) { moveTo(12f, 10f); lineTo(12f, 20.4f) }
        for (r in listOf(5.4f, 9.2f)) { stroke(1.6f) { arc(12f, 9.6f, r, -48f, 48f) }; stroke(1.6f) { arc(12f, 9.6f, r, 132f, 228f) } }
    }

    val Alarm = symbol("alarm") {
        stroke(1.7f) { arc(12f, 12.8f, 8f, 0f, 360f); close() }
        stroke(1.7f) { moveTo(12f, 8.2f); lineTo(12f, 13f); lineTo(8.8f, 13f) }
        stroke(1.7f) { moveTo(6.4f, 18.8f); lineTo(4.8f, 20.6f); moveTo(17.6f, 18.8f); lineTo(19.2f, 20.6f) }
        stroke(2f) { moveTo(2.9f, 6.6f); lineTo(6.6f, 3.4f); moveTo(21.1f, 6.6f); lineTo(17.4f, 3.4f) }
    }

    val Mic = symbol("mic") {
        stroke(1.6f) {
            moveTo(9.76f, 4.02f); arcTo(2.24f, 2.24f, 0f, false, true, 14.24f, 4.02f); lineTo(14.24f, 12.82f)
            arcTo(2.24f, 2.24f, 0f, false, true, 9.76f, 12.82f); close()
        }
        stroke(1.7f) {
            moveTo(6.68f, 10.24f); lineTo(6.68f, 12.2f); arcTo(5.32f, 5.32f, 0f, false, false, 17.32f, 12.2f); lineTo(17.32f, 10.24f)
            moveTo(12f, 17.5f); lineTo(12f, 22f); moveTo(8.36f, 22f); lineTo(15.64f, 22f)
        }
    }

    val MicFill = symbol("mic.fill") {
        solid {
            moveTo(9f, 6f); arcTo(3f, 3f, 0f, false, true, 15f, 6f); lineTo(15f, 11.67f)
            arcTo(3f, 3f, 0f, false, true, 9f, 11.67f); close()
        }
        stroke(1.67f) {
            moveTo(6.5f, 10.4f); lineTo(6.5f, 11.67f); arcTo(5.5f, 5.5f, 0f, false, false, 17.5f, 11.67f); lineTo(17.5f, 10.4f)
            moveTo(12f, 17.17f); lineTo(12f, 20.5f); moveTo(8.17f, 20.5f); lineTo(15.83f, 20.5f)
        }
    }

    val Stopwatch = symbol("stopwatch") {
        stroke(1.7f) { arc(12f, 13.2f, 8.4f, 0f, 360f); close() }
        stroke(1.7f) { moveTo(10f, 2.2f); lineTo(14f, 2.2f); moveTo(12f, 2.2f); lineTo(12f, 4.4f); moveTo(18.6f, 5.2f); lineTo(20f, 6.6f); moveTo(12f, 8.4f); lineTo(12f, 13.4f) }
        solid { arc(12f, 13.4f, 1.5f, 0f, 360f); close() }
    }

    private fun ImageVector.Builder.links(slash: Boolean) {
        stroke(2f) { arc(8.2f, 12f, 5.2f, 40f, 320f) }
        stroke(2f) { arc(15.8f, 12f, 5.2f, -140f, 140f) }
        if (!slash) stroke(2f) { moveTo(8.6f, 12f); lineTo(15.4f, 12f) }
        if (slash) stroke(1.6f) { moveTo(4.6f, 4.2f); lineTo(19.4f, 19.8f) }
    }
    val Personalhotspot = symbol("personalhotspot") { links(slash = false) }
    val PersonalhotspotSlash = symbol("personalhotspot.slash") { links(slash = true) }
}
