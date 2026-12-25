package io.github.gerhartdergeile.blazeui

import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class ControlScrubFrame(
    val scale: Float, val alpha: Float, val shift: Float,
    val header: Float,
    val symbols: List<Float>,
) {
    fun symbol(i: Int) = symbols.getOrElse(i) { 1f }

    companion object { val REST = ControlScrubFrame(1f, 1f, 0f, 1f, emptyList()) }
}

internal class ControlScrub {
    private val scale = GlassSpringTrack(1.0)
    private val alpha = GlassSpringTrack(1.0)
    private val shift = GlassSpringTrack(0.0)
    private val header = GlassSpringTrack(1.0)
    private val pop = GlassSpringTrack(1.0)
    private var poppedAt = Double.NEGATIVE_INFINITY
    private var symbols = emptyList<GlassSpringTrack>()
    private var down = Double.NaN
    var scrubbing = false
        private set
    val touched get() = !down.isNaN()

    fun touch(t: Double, y: Double, at: Int, pages: Int) = begin(t, y, at, pages, scrubs = false)

    fun takeOver(t: Double, y: Double, at: Int, pages: Int) = begin(t, y, at, pages, scrubs = true)

    private fun begin(t: Double, y: Double, at: Int, pages: Int, scrubs: Boolean) {
        if (symbols.size != pages) symbols = List(pages) { GlassSpringTrack(1.0) }
        down = y; scrubbing = scrubs
        if (scrubs) header.settle(t, 0.0)
        scale.follow(t, if (scrubs) SCRUBBED_SCALE else TOUCHED_SCALE); alpha.follow(t, TOUCHED_ALPHA)
        symbols.forEachIndexed { i, s -> s.settle(t, if (i == at) TOUCHED_SYMBOL else 1.0) }
    }

    fun move(t: Double, y: Double, at: Int, height: Double): Int {
        if (!touched) return at
        val way = y - down
        val free = (height - 2 * EDGE).coerceAtLeast(0.0) / 2 - ROWS_HEIGHT * SCRUBBED_SCALE / 2
        val room = if (way < 0) down else height - down
        shift.animate(t, if (room > 0 && free > 0) free * (way / room).coerceIn(-1.0, 1.0) else 0.0, FOLLOW_DAMPING, FOLLOW_RESPONSE)
        if (!scrubbing && abs(way) > SLOP) { scrubbing = true; scale.follow(t, SCRUBBED_SCALE); header.settle(t, 0.0) }
        if (!scrubbing) return at
        val to = pageAt(y, symbols.size, height)
        if (to != at) { pop.snap(POP_SCALE); pop.animate(t, 1.0, POP_DAMPING, POP_RESPONSE); poppedAt = t }
        symbols.forEachIndexed { i, s ->
            val far = abs(symbolY(i, symbols.size, height) - (y + FOCUS))
            s.animate(t, if (i == to) CURRENT_SYMBOL else (NEAR_SYMBOL - far * SYMBOL_FALL).coerceAtLeast(1.0), SYMBOL_DAMPING, RESPONSE)
        }
        return to
    }

    fun release(t: Double) {
        down = Double.NaN; scrubbing = false
        scale.follow(t, 1.0); alpha.follow(t, 1.0); header.settle(t, 1.0); shift.follow(t, 0.0)
        symbols.forEach { it.settle(t, 1.0) }
    }

    fun rest() {
        down = Double.NaN; scrubbing = false
        listOf(scale, alpha, header, pop).forEach { it.snap(1.0) }; shift.snap(0.0); symbols.forEach { it.snap(1.0) }
        poppedAt = Double.NEGATIVE_INFINITY
    }

    fun settled(t: Double) = !touched && listOf(scale, alpha, header, pop).all { it.settled(t) } && shift.settled(t, 0.02) &&
        symbols.all { it.settled(t) } && t - poppedAt > POP_FADE

    fun frame(t: Double): ControlScrubFrame {
        val shown = ((t - poppedAt) / POP_FADE).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
        return ControlScrubFrame((scale.value(t) * pop.value(t)).toFloat(), (alpha.value(t) * (POP_ALPHA + (1 - POP_ALPHA) * shown)).toFloat().coerceIn(0f, 1f),
            shift.value(t).toFloat(), header.value(t).toFloat().coerceIn(0f, 1f), symbols.map { it.value(t).toFloat() })
    }

    private fun GlassSpringTrack.settle(t: Double, to: Double) = animate(t, to, 1.0, RESPONSE)
    private fun GlassSpringTrack.follow(t: Double, to: Double) = animate(t, to, PAGE_DAMPING, PAGE_RESPONSE)

    companion object {
        const val SYMBOL_STEP = 55.2
        fun symbolY(i: Int, count: Int, height: Double) = height / 2 + (i - (count - 1) / 2.0) * SYMBOL_STEP
        fun pageAt(y: Double, count: Int, height: Double) = ((y - height / 2) / SYMBOL_STEP + (count - 1) / 2.0).roundToInt().coerceIn(0, count - 1)
        fun zone(count: Int, start: Float, width: Float, height: Float) = Rect(start, symbolY(0, count, height.toDouble()).toFloat() - ZONE,
            width, symbolY(count - 1, count, height.toDouble()).toFloat() + ZONE)
        private const val ZONE = 24f
        fun symbolX(scale: Float) = -31.4f * (scale - 1f)

        private const val RESPONSE = 0.2
        private const val PAGE_DAMPING = 0.845
        private const val PAGE_RESPONSE = 0.531
        private const val FOLLOW_DAMPING = 0.86
        private const val FOLLOW_RESPONSE = 0.325
        private const val SLOP = 16.0
        private const val EDGE = 50.0
        private const val TOUCHED_SCALE = 0.95
        private const val TOUCHED_ALPHA = 0.7
        private const val SCRUBBED_SCALE = 0.8
        private val ROWS_HEIGHT = (ControlGrid.CELL + (ControlGrid.ROWS - 1) * ControlGrid.STEP).toDouble()
        private const val POP_SCALE = 0.9
        private const val POP_ALPHA = 0.75
        private const val POP_FADE = 0.15
        private const val POP_DAMPING = 0.525
        private const val POP_RESPONSE = 0.436
        private const val TOUCHED_SYMBOL = 1.46
        private const val CURRENT_SYMBOL = 2.38
        private const val NEAR_SYMBOL = 1.665
        private const val SYMBOL_FALL = 0.0029
        private const val FOCUS = 24.0
        private const val SYMBOL_DAMPING = 0.525
    }
}
