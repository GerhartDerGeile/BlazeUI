package io.github.gerhartdergeile.blazeui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

internal data class SigiIslandFrame(
    val shape: Float,
    val stretch: Float,
    val glass: Float,
    val card: Float,
    val cardShape: Float,
    val textBlur: Float,
    val talk: Float = 0f,
    val think: Float = 0f,
    val dots: Boolean = false,
    val resolved: Float = 1f,
    val light: Float = 0f,
    val ring: Float = 1f,
    val flare: Float = 0f,
    val answer: Float = 0f,
    val grown: Float = 0f,
    val window: Float = 0f,
    val full: Float = 0f,
    val typed: Float = 0f,
) {
    val softness get() = 15f * (talk * (1f - think) * shape).coerceIn(0f, 1f)

    companion object {
        val CLOSED = SigiIslandFrame(0f, 0f, 0f, 0f, 0f, 1f)
        val OPEN = SigiIslandFrame(1f, 0f, 1f, 1f, 1f, 0f)
    }
}

/** What a [BlazeSigiIsland] is doing. */
enum class BlazeSigiPhase {
    /** The text field, and the content below it. */
    Search,
    /** A glass bubble with a wave of light that follows the voice. */
    Listening,
    /** A low glass pill with six turning dots; in the open window the dots stand among the messages. */
    Thinking,
    /** The last answer. A finger pulls it down, or a tap opens it, to a window with the whole conversation. */
    Answer,
}

internal val BlazeSigiPhase.talks get() = this == BlazeSigiPhase.Listening || this == BlazeSigiPhase.Thinking

internal class SigiIslandMotion {
    private val shape = GlassSpringTrack(0.0)
    private val stretch = GlassSpringTrack(0.0)
    private val glass = GlassSpringTrack(0.0)
    private val card = GlassSpringTrack(0.0)
    private val cardShape = GlassSpringTrack(0.0)
    private val talk = GlassSpringTrack(0.0)
    private val think = GlassSpringTrack(0.0)
    private val resolved = GlassSpringTrack(1.0)
    private var lightFrom = 0.0; private var lightTo = 0.0; private var lightStart = 0.0; private var lightTime = 1.0
    private var dots = false
    private val ring = GlassSpringTrack(1.0)
    private var flareFrom = Double.NEGATIVE_INFINITY
    var phase = BlazeSigiPhase.Search
        private set
    private val answer = GlassSpringTrack(0.0)
    private val grown = GlassSpringTrack(0.0)
    private val parts = GlassSpringTrack(0.0)
    private val full = GlassSpringTrack(0.0)
    private val typed = GlassSpringTrack(0.0)
    private var lines = 0.0
    var window = false
        private set
    var windowHeight = 556.0
    private var fills = false
    private var from = 0.0
    private var time = Double.NaN
    private val pending = ArrayList<(Double) -> Unit>()
    var open = false
        private set
    var dragging = false
        private set
    private var progress = 0.0
    private var lit = false
    private var carded = false

    fun goTo(open: Boolean) {
        if (dragging || this.open == open) return
        this.open = open
        if (!open) window = false
        fills = false
        pending += { t -> settle(t, open) }
    }

    fun type(extra: Double) {
        if (extra == lines) return
        lines = extra
        if (time.isNaN() && !open && pending.isEmpty()) typed.snap(extra) else pending += { t -> typed.animate(t, extra, STAGE.damping, STAGE.response) }
    }

    fun show(next: BlazeSigiPhase) {
        if (next == phase) return
        val before = phase
        phase = next
        if (window && (next == BlazeSigiPhase.Thinking || next == BlazeSigiPhase.Answer)) return
        window = false
        val talks = if (next.talks) 1.0 else 0.0
        val thinks = if (next == BlazeSigiPhase.Thinking) 1.0 else 0.0
        if (time.isNaN() && !open && pending.isEmpty()) {
            talk.snap(talks); think.snap(thinks); dots = thinks == 1.0
            answer.snap(if (next == BlazeSigiPhase.Answer) 1.0 else 0.0)
            return
        }
        pending += { t ->
            talk.animate(t, talks, CHANGE.damping, CHANGE.response)
            answer.animate(t, if (next == BlazeSigiPhase.Answer) 1.0 else 0.0, APPEAR.damping, APPEAR.response)
            grow(t, 0.0, APPEAR); parts.animate(t, 0.0, APPEAR.damping, APPEAR.response)
            if (talks == 1.0) {
                if (!before.talks) think.snap(thinks)
                else {
                    think.animate(t, thinks, CHANGE.damping, CHANGE.response)
                    resolved.snap(0.0); resolved.animate(t, 1.0, CHANGE.damping, CHANGE.response)
                }
                dots = thinks == 1.0
                if (dots) unfoldRing(t)
                if (before.talks) flareFrom = t
            }
            if (open) { show(t, next == BlazeSigiPhase.Search); shine(t, talks == 1.0) }
        }
    }

    private fun unfoldRing(t: Double) { ring.snap(0.0); ring.animate(t, 1.0, RING.damping, RING.response) }

    private fun flareAt(t: Double) = (1 - (t - flareFrom - 0.95) / 0.25).coerceIn(0.0, 1.0)

    private fun shine(t: Double, on: Boolean) {
        if (lightTo == (if (on) 1.0 else 0.0)) return
        lightFrom = lightAt(t); lightTo = if (on) 1.0 else 0.0
        if (on && dots) unfoldRing(t)
        lightStart = if (on) t + 0.18 else t; lightTime = if (on) 0.2 else 0.32
    }
    private fun lightAt(t: Double) = lightFrom + (lightTo - lightFrom) * ((t - lightStart) / lightTime).coerceIn(0.0, 1.0)

    private fun grow(t: Double, to: Double, s: Spring) = grown.animate(t, to, s.damping, s.response)

    fun openWindow() {
        if (dragging || window || !open || phase != BlazeSigiPhase.Answer) return
        window = true
        pending += { t -> settleWindow(t) }
    }

    fun fitWindow(height: Double) {
        if (height == windowHeight) return
        windowHeight = height
        if (window && !dragging && !fills) pending += { t -> settleWindow(t) }
    }

    private fun settleWindow(t: Double) {
        grow(t, windowHeight - SigiIslandLayout.SEARCH_HEIGHT, APPEAR)
        parts.animate(t, 1.0, APPEAR.damping, APPEAR.response)
        shape.animate(t, 1.0, APPEAR.damping, APPEAR.response); stretch.animate(t, 0.0, APPEAR.damping, APPEAR.response)
        progress = 1.0
    }

    fun fill() { if (window) { fills = true; pending += { t -> full.animate(t, 1.0, APPEAR.damping, APPEAR.response); parts.animate(t, 0.0, APPEAR.damping, APPEAR.response) } } }
    val filled get() = !time.isNaN() && full.value(time) > 0.995

    private val chats get() = open && (window || phase == BlazeSigiPhase.Answer)

    fun grab() { dragging = true; progress = if (open) 1.0 else 0.0; from = if (window) windowHeight - SigiIslandLayout.SEARCH_HEIGHT else 0.0 }

    fun drag(travel: Double) {
        if (!dragging) return
        if (chats && from + travel > 0) {
            pending += { t ->
                val x = from + sign(travel) * max(abs(travel) - SLOP, 0.0)
                val most = windowHeight - SigiIslandLayout.SEARCH_HEIGHT
                grow(t, x.coerceIn(0.0, most) + rubber(x - most), STAGE)
                shape.animate(t, 1.0, STAGE.damping, STAGE.response)
            }
            return
        }
        val from = open
        pending += { t ->
            val x = (if (from) WAY else 0.0) + travel
            val past = sign(travel) * max(abs(travel) - SLOP, 0.0)
            progress = ((if (from) 1.0 else 0.0) + past / (WAY - SLOP)).coerceIn(0.0, 1.0)
            light(t, true)
            shape.animate(t, progress, STAGE.damping, STAGE.response)
            stretch.animate(t, rubber(x - WAY), STAGE.damping, STAGE.response)
            val opens = if (from) travel > -DECIDES else x >= DECIDES
            show(t, opens && phase == BlazeSigiPhase.Search); shine(t, opens && phase.talks)
        }
    }

    fun release(travel: Double, velocity: Double): Boolean {
        if (!dragging) return open
        dragging = false
        if (chats) {
            val down = velocity >= DECIDING_VELOCITY || (velocity > -DECIDING_VELOCITY && travel >= DECIDES)
            val up = velocity <= -DECIDING_VELOCITY || (velocity < DECIDING_VELOCITY && travel <= -DECIDES)
            if (!up) {
                if (down) window = true
                pending += { t -> if (window) settleWindow(t) else settle(t, true) }
                return true
            }
            window = false; open = false
            pending += { t -> settle(t, false) }
            return false
        }
        val opens = when {
            velocity >= DECIDING_VELOCITY -> true
            velocity <= -DECIDING_VELOCITY -> false
            else -> if (open) travel > -DECIDES else travel >= DECIDES
        }
        val was = open
        open = opens
        pending += { t -> settle(t, opens, back = !was) }
        return opens
    }

    private fun settle(t: Double, open: Boolean, back: Boolean = false) {
        val s = if (open && phase.talks) CHANGE else if (open || back) STAGE else CLOSE
        shape.animate(t, if (open) 1.0 else 0.0, s.damping, s.response)
        stretch.animate(t, 0.0, s.damping, s.response)
        light(t, open)
        show(t, open && phase == BlazeSigiPhase.Search); shine(t, open && phase.talks)
        if (!window) { grow(t, 0.0, s); parts.animate(t, 0.0, CLOSE.damping, CLOSE.response) }
        progress = if (open) 1.0 else 0.0
    }

    private fun light(t: Double, on: Boolean) {
        if (on == lit) return
        lit = on
        val s = if (on) APPEAR else CLOSE
        glass.animate(t, if (on) 1.0 else 0.0, s.damping, s.response)
    }

    private fun show(t: Double, on: Boolean) {
        if (on == carded) return
        carded = on
        val s = if (on) APPEAR else CLOSE
        card.animate(t, if (on) 1.0 else 0.0, s.damping, s.response)
    }

    fun step(now: Double): SigiIslandFrame {
        if (time.isNaN()) time = now
        pending.forEach { it(time) }; pending.clear()
        time = max(time, now)
        cardShape.animate(time, if (carded) shape.value(time) else 0.0, FOLLOW.damping, FOLLOW.response)
        val s = shape.value(time).toFloat(); val c = card.value(time).toFloat().coerceIn(0f, 1f)
        val written = typed.value(time).toFloat() * s.coerceIn(0f, 1f) * (1f - talk.value(time).toFloat().coerceIn(0f, 1f)) * (1f - answer.value(time).toFloat().coerceIn(0f, 1f))
        return SigiIslandFrame(s, stretch.value(time).toFloat(), glass.value(time).toFloat().coerceIn(0f, 1f), c, cardShape.value(time).toFloat(),
            ((1f - BLUR_SHARE * s.coerceIn(0f, 1f)) * (1f - c)).coerceIn(0f, 1f),
            talk.value(time).toFloat(), think.value(time).toFloat(), dots, resolved.value(time).toFloat().coerceIn(0f, 1f), lightAt(time).toFloat(),
            ring.value(time).toFloat(), flareAt(time).toFloat(),
            answer.value(time).toFloat().coerceIn(0f, 1f), grown.value(time).toFloat().coerceAtLeast(0f), parts.value(time).toFloat().coerceIn(0f, 1f), full.value(time).toFloat().coerceIn(0f, 1f), written.coerceAtLeast(0f))
    }

    val settled get() = !dragging && pending.isEmpty() && !time.isNaN() && stretch.settled(time, 0.02) && grown.settled(time, 0.02) && typed.settled(time, 0.02) &&
        listOf(shape, glass, card, cardShape, talk, think, resolved, ring, answer, parts, full).all { it.settled(time) } && lightAt(time) == lightTo && flareAt(time) == 0.0

    fun rest(): SigiIslandFrame {
        time = Double.NaN
        val to = if (open) 1.0 else 0.0
        val talks = phase.talks && !window
        val answers = phase == BlazeSigiPhase.Answer || window
        val below = if (phase == BlazeSigiPhase.Search) to else 0.0
        shape.snap(to); glass.snap(to); card.snap(below); cardShape.snap(below); stretch.snap(0.0)
        talk.snap(if (talks) 1.0 else 0.0); resolved.snap(1.0); ring.snap(1.0); flareFrom = Double.NEGATIVE_INFINITY
        answer.snap(if (answers) 1.0 else 0.0)
        val tall = if (window) windowHeight - SigiIslandLayout.SEARCH_HEIGHT else 0.0
        typed.snap(lines); grown.snap(tall); parts.snap(if (window) 1.0 else 0.0); full.snap(0.0)
        if (talks) { dots = phase == BlazeSigiPhase.Thinking; think.snap(if (dots) 1.0 else 0.0) }
        lightTo = if (open && talks) 1.0 else 0.0; lightFrom = lightTo
        lit = open; carded = open && phase == BlazeSigiPhase.Search
        return when {
            !open -> SigiIslandFrame.CLOSED
            talks -> SigiIslandFrame(1f, 0f, 1f, 0f, 0f, 1f, 1f, if (dots) 1f else 0f, dots, 1f, 1f)
            answers -> SigiIslandFrame(1f, 0f, 1f, 0f, 0f, 1f, answer = 1f, grown = tall.toFloat(), window = if (window) 1f else 0f)
            else -> SigiIslandFrame.OPEN.copy(typed = lines.toFloat())
        }
    }

    fun snapClosed(): SigiIslandFrame { open = false; window = false; fills = false; dragging = false; pending.clear(); return rest() }

    private class Spring(k: Double, c: Double) { val damping = min(c / (2 * sqrt(k)), 1.0); val response = 2 * PI / sqrt(k) }

    companion object {
        const val WAY = 80.0
        const val SLOP = 10.0
        const val DECIDES = 50.0
        private const val DECIDING_VELOCITY = 300.0
        private const val BLUR_SHARE = 0.88f
        private val STAGE = Spring(237.159, 22.484)
        private val APPEAR = Spring(438.649, 41.888)
        private val FOLLOW = Spring(17.0 * 17.0, 2 * 0.7 * 17.0)
        private val CLOSE = Spring(27.9 * 27.9, 2 * 27.9)
        private val CHANGE = Spring(400.0, 40.0)
        private val RING = Spring(6.4 * 6.4, 2 * 0.575 * 6.4)
        private const val REACH = 65.0
        fun rubber(x: Double) = if (x <= 0) 0.0 else (1 - 1 / (x * 0.5 / REACH + 1)) * REACH
    }
}

internal data class SigiIslandLayout(val width: Float, val pillTop: Float = 14f, val height: Float = 874f) {
    val searchWidth = min(width - 2 * MARGIN, 440f - 2 * MARGIN)

    private fun SigiIslandFrame.of(search: Float, listening: Float, thinking: Float) = lerp(search, lerp(listening, thinking, think), talk)

    val windowWidth = min(width - 2 * WINDOW_MARGIN, 440f - 2 * WINDOW_MARGIN)
    fun wide(f: SigiIslandFrame) = (f.grown / 60f).coerceIn(0f, 1f)
    fun radius(f: SigiIslandFrame): Float {
        val r = island(f); val round = min(r.width, r.height - f.typed) / 2f
        return if (f.grown <= 0f) round else lerp(min(round, WINDOW_RADIUS), 0f, ((f.full - 0.8f) / 0.2f).coerceIn(0f, 1f))
    }

    fun islandWidth(f: SigiIslandFrame) = PILL_WIDTH + (f.of(searchWidth, 165f, 222.67f) - PILL_WIDTH) * f.shape
    fun islandHeight(f: SigiIslandFrame) = PILL_HEIGHT + (f.of(SEARCH_HEIGHT, 122f, 64f) - PILL_HEIGHT) * f.shape + f.stretch + f.typed
    fun island(f: SigiIslandFrame): Rect {
        if (f.grown > 0f) {
            val k = wide(f)
            val w = lerp(islandWidth(f), windowWidth, k); val top = lerp(pillTop + (MARGIN - pillTop) * f.shape, WINDOW_MARGIN, k)
            val at = Rect(Offset((width - w) / 2f, top), Size(w, islandHeight(f) + f.grown))
            return Rect(lerp(at.left, 0f, f.full), lerp(at.top, 0f, f.full), lerp(at.right, width, f.full), lerp(at.bottom, height, f.full))
        }
        val w = islandWidth(f)
        return Rect(Offset((width - w) / 2f, pillTop + (f.of(MARGIN, 5f, MARGIN) - pillTop) * f.shape), Size(w, islandHeight(f)))
    }

    fun breathing(f: SigiIslandFrame, seconds: Double): Rect {
        val r = island(f)
        val much = f.talk.coerceIn(0f, 1f) * (1f - f.think.coerceIn(0f, 1f)) * f.shape.coerceIn(0f, 1f)
        if (much <= 0f) return r
        var left = r.left; var top = r.top; var right = r.right; var bottom = r.bottom
        for (i in 0..2) {
            val s = 1f + much * (0.02f + 0.0205f * sin(2 * PI / 2.13 * (seconds - 0.15 * i)).toFloat())
            val x = r.left + r.width * BREATH_X[i]; val y = r.top + r.height * BREATH_Y[i]
            left = min(left, x + (r.left - x) * s); right = max(right, x + (r.right - x) * s)
            top = min(top, y + (r.top - y) * s); bottom = max(bottom, y + (r.bottom - y) * s)
        }
        return Rect(left, top, right, bottom)
    }

    fun cover(f: SigiIslandFrame): Rect = island(f).let { Rect(it.center.x - 54f, it.top + 2.33f, it.center.x + 54f, it.top + 52.33f) }

    fun light(f: SigiIslandFrame): Rect {
        val r = island(f); val k = f.think
        val w = lerp(lerp(r.width, 183f, f.flare), 64f, k); val h = lerp(lerp(r.height, 183f, f.flare), 64f, k)
        val x = lerp(r.center.x, r.left + 32f, k); val y = r.center.y + 6.67f * (1f - k)
        return Rect(x - w / 2f, y - h / 2f, x + w / 2f, y + h / 2f)
    }

    fun cardWidth(f: SigiIslandFrame) = PILL_WIDTH + (searchWidth - PILL_WIDTH) * f.cardShape
    fun cardTop(f: SigiIslandFrame) = island(f).bottom + MARGIN

    fun black(f: SigiIslandFrame): Rect {
        val g = f.glass
        if (f.grown > 0f) {
            val r = island(f); val k = wide(f)
            val w = r.width * lerp((searchWidth + 107.43f) / searchWidth, 2.7248f, k); val h = r.height * lerp(2.2648f, 2.1558f, k)
            val y = r.top + lerp(-29.34f, -49f, k)
            return Rect(Offset((width - w) / 2f, y - h / 2f), Size(w, h))
        }
        val far = ((f.typed - LINE) / LINE).coerceIn(0f, 1f)
        val w = 634.39f + (f.of(searchWidth + 107.43f, 207f, 352f) - 634.39f) * g + 0.4172f * f.typed * far * g
        val open = f.of(2.2648f * max(islandHeight(f) - f.typed, SEARCH_HEIGHT), 213f, 216f)
        val h = 338.33f + (open - 338.33f) * g + lerp(2.2648f, 1.4108f, far) * f.typed * g
        val y = island(f).top + (-60f + (f.of(-29.34f, -11.67f, -37.33f) + 60f) * g) + 0.2987f * f.typed * far * g
        return Rect(Offset((width - w) / 2f, y - h / 2f), Size(w, h))
    }
    fun blackSoftness(f: SigiIslandFrame) = if (f.grown > 0f) lerp(27f, 51.2f, wide(f)) else 40f + (f.of(27f, 16.67f, 18f) - 40f) * f.glass + 0.03f * f.typed * f.glass

    companion object {
        const val PILL_WIDTH = 94.67f
        const val PILL_HEIGHT = 36.67f
        const val SEARCH_HEIGHT = 100.67f
        const val LINE = 25.07f
        const val MARGIN = 13.67f
        const val CARD_RADIUS = 44f
        const val WINDOW_MARGIN = 8f
        const val WINDOW_RADIUS = 58.67f
        const val WINDOW_SHARE = 0.636f
        private val BREATH_X = floatArrayOf(0.5f, 0.718f, 0.282f)
        private val BREATH_Y = floatArrayOf(-0.041f, 0.35f, 0.35f)
    }
}
