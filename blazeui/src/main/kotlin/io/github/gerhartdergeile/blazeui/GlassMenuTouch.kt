package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.tanh

internal object GlassMenuFlex {
    private const val INSIDE = 40.0
    private const val PULSE_NORM = 8000.0
    private const val PULSE_X = 50.0
    private const val PULSE_Y = 32.0
    private const val PULSE_DRIFT = 0.7
    private const val MIN = 0.9
    private const val MAX = 1.1
    const val TRACKING_DAMPING = 0.487
    const val TRACKING_RESPONSE = 0.172
    const val FOLLOW_DAMPING = 0.548
    const val FOLLOW_RESPONSE = 0.574

    internal fun softClamp(x: Double, lo: Double, hi: Double): Double {
        val r = (hi - lo) / 3.0
        return when {
            x < lo -> lo + r * tanh(0.55 * (x - lo) / r)
            x > hi -> hi + r * tanh(0.55 * (x - hi) / r)
            else -> x
        }
    }

    fun target(width: Double, height: Double, tx: Double, ty: Double, cx: Double, cy: Double, velocityY: Double, anchor: Double,
        threshold: Double = GlassPressProfile.MENU.scaleDistanceThreshold): GlassFlex {
        fun stretch(t: Double, c: Double, side: Double) = if (t == 0.0) 0.0 else (abs(t) - abs(c) + abs(c) / side * INSIDE) / threshold
        val dx = stretch(tx, cx, width)
        val dy = stretch(ty, cy, height)
        val p = velocityY * anchor / PULSE_NORM
        val px = 1 - p * PULSE_X / width
        val py = 1 + p * PULSE_Y / height
        return GlassFlex(softClamp((1 + dx - dy) * px, MIN, MAX), softClamp((1 - dx + dy) * py, MIN, MAX),
            width * dx * sign(tx), height * dy * sign(ty) + (py - 1) * height * PULSE_DRIFT * anchor)
    }

    fun targetForFinger(width: Double, height: Double, startX: Double, startY: Double, x: Double, y: Double,
        velocityY: Double, anchor: Double): GlassFlex {
        var flex = GlassFlex.IDENTITY
        repeat(12) {
            val lx = width / 2 + (x - width / 2 - flex.driftX * flex.scaleX) / flex.scaleX
            val top = flex.driftY * flex.scaleY + height * (1 - flex.scaleY) * (1 - anchor) / 2
            val ly = (y - top) / flex.scaleY
            flex = target(width, height, lx - startX, ly - startY,
                lx.coerceIn(0.0, width) - startX, ly.coerceIn(0.0, height) - startY, velocityY, anchor)
        }
        return flex
    }
}

internal data class GlassMenuFinger(val startX: Double, val startY: Double, val x: Double, val y: Double)

@Composable
internal fun rememberGlassMenuFlex(width: Double, height: Double, anchor: Double, finger: () -> GlassMenuFinger?): GlassFlexState {
    val state = remember { GlassFlexState() }
    val read = rememberUpdatedState(finger)
    LaunchedEffect(state, width, height, anchor) {
        val springs = GlassPressProfile.MENU.springs.copy(trackingDampingRatio = GlassMenuFlex.TRACKING_DAMPING,
            trackingResponse = GlassMenuFlex.TRACKING_RESPONSE)
        val followSettings = springs.copy(trackingDampingRatio = GlassMenuFlex.FOLLOW_DAMPING, trackingResponse = GlassMenuFlex.FOLLOW_RESPONSE)
        var follow = GlassPressSpring(0.0)
        var held: GlassMenuFinger? = null
        var last = -1L
        while (true) {
            if (read.value() == null && held == null && state.springs.all { it.atRest }) {
                last = -1L
                snapshotFlow { read.value() }.first { it != null }
            }
            val f = read.value()
            val now = withFrameNanos { it }
            val dt = if (last < 0) 0.0 else (now - last) / 1e9
            last = now
            if (f != null && (held == null || held.startX != f.startX || held.startY != f.startY)) follow = GlassPressSpring(0.0)
            held = f
            val goal = if (f == null) GlassFlex.IDENTITY else {
                follow.retarget(f.y - f.startY, true, followSettings)
                follow.step(dt)
                GlassMenuFlex.targetForFinger(width, height, f.startX, f.startY, f.x, f.y, follow.velocity, anchor)
            }
            listOf(goal.scaleX, goal.scaleY, goal.driftX, goal.driftY).forEachIndexed { i, g ->
                state.springs[i].retarget(g, f != null, springs)
                state.springs[i].step(dt)
            }
            state.value = state.springs.let { GlassFlex(it[0].value, it[1].value, it[2].value, it[3].value) }
        }
    }
    return state
}

internal class GlassRowHighlight {
    private val row = GlassSpringTrack(0.0)
    private val fade = GlassSpringTrack(0.0)
    private var shown = -1

    fun mark(now: Double, index: Int): Boolean {
        if (index == shown) return false
        shown = index
        if (index < 0) { fade.animate(now, 0.0, 1.0, FADE); return false }
        if (alpha(now) < INVISIBLE) row.snap(index.toDouble()) else row.animate(now, index.toDouble(), 1.0, MOVE)
        fade.animate(now, 1.0, 1.0, FADE)
        return true
    }

    fun reset() { shown = -1; row.snap(0.0); fade.snap(0.0) }

    fun position(now: Double): Double = row.value(now)
    fun alpha(now: Double): Double = fade.value(now).coerceIn(0.0, 1.0)
    fun settled(now: Double): Boolean = row.settled(now, 1e-3) && fade.settled(now, 1e-3)

    companion object {
        const val MOVE = 0.12
        const val FADE = 0.3
        private const val INVISIBLE = 0.01
    }
}

internal object GlassContextPress {
    const val EFFECT_START = 0.15
    const val CLICK_DOWN = 0.4
    const val OPEN = CLICK_DOWN
    const val TIMEOUT = 0.725
    const val CLICK_HAPTIC = OPEN
    const val GROW = 8.0
    const val LIFT_POINTS = 26.0
    const val LIFT_MAX = 1.15
    const val PLATTER_CORNER = 13f
    const val PLATTER_SHADOW_OPACITY = 0.3f
    const val PLATTER_SHADOW_RADIUS = 20f

    fun progress(t: Double): Double {
        val r = t / CLICK_DOWN
        val from = EFFECT_START / CLICK_DOWN
        return ((r - from) / (1 - from)).coerceIn(0.0, 1.0) + max(0.0, min(t, TIMEOUT) / CLICK_DOWN - 1)
    }

    fun scale(side: Double, progress: Double): Double = 1 + progress * (max(0.9, (side + GROW) / side) - 1)

    fun openScale(side: Double): Double = min(LIFT_MAX, (side + LIFT_POINTS) / side)
}

internal object GlassContextPan {
    const val HYSTERESIS = 10f
    private const val COEFFICIENT = 0.2
    private const val RANGE = 15.0
    const val RELEASE_DAMPING = 0.812
    const val RELEASE_RESPONSE = 0.575
    const val TRACKING_DAMPING = 0.8
    const val TRACKING_RESPONSE = 0.4

    fun translation(tx: Double, ty: Double): Pair<Double, Double> {
        val len = hypot(tx, ty)
        if (len == 0.0) return 0.0 to 0.0
        val b = RANGE * (1 - 1 / (len / RANGE * COEFFICIENT + 1))
        return tx / len * b to min(0.0, ty / len * b)
    }
}

internal class GlassScrub {
    var marked = -1
        private set

    fun move(index: Int, began: Boolean): Boolean {
        val new = index >= 0 && index != marked
        marked = index
        return new && !began
    }

    fun end(): Int = marked.also { marked = -1 }
}

internal fun Modifier.outsideTap(key: Any?, inside: (Offset) -> Boolean, onTap: () -> Unit): Modifier = pointerInput(key) {
    awaitEachGesture {
        val first = awaitFirstDown(requireUnconsumed = false)
        first.consume()
        var ok = !inside(first.position)
        while (true) {
            val c = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
            if ((c.position - first.position).getDistance() > GlassTap.MOVEMENT * density) ok = false
            val cancelled = !c.pressed && c.isConsumed
            c.consume()
            if (!c.pressed) {
                if (ok && !cancelled && c.uptimeMillis - first.uptimeMillis <= GlassTap.DURATION_MS) onTap()
                break
            }
        }
    }
}

internal object GlassMenuPress {
    const val DELAY_MS = 150L
    const val DELAY_SCROLLING_MS = 300L
    const val MOVEMENT = 10f
    const val HANDOFF = 10f
}

/** Opens a menu as the iOS menu buttons do, see [GlassMenuPress]. Includes [blazeAnchor]. */
fun Modifier.blazeMenuButton(anchor: BlazeAnchor, insideScroll: Boolean = false, onOpen: () -> Unit): Modifier = this
    .blazeAnchor(anchor)
    .semantics { role = Role.Button; onClick { onOpen(); true } }
    .pointerInput(anchor, insideScroll) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            fun valid(p: Offset) = abs(p.x - down.position.x) <= GlassMenuPress.MOVEMENT * density &&
                abs(p.y - down.position.y) <= GlassMenuPress.MOVEMENT * density &&
                p.x >= 0 && p.y >= 0 && p.x <= size.width && p.y <= size.height
            var at = down.position
            var up = false
            val early = withTimeoutOrNull(if (insideScroll) GlassMenuPress.DELAY_SCROLLING_MS else GlassMenuPress.DELAY_MS) {
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                    at = c.position
                    if (c.isConsumed) return@withTimeoutOrNull false
                    if (!c.pressed) { up = true; return@withTimeoutOrNull valid(at) }
                    if (!valid(at)) return@withTimeoutOrNull false
                }
                @Suppress("UNREACHABLE_CODE") false
            }
            var open = early ?: true
            if (early == false && !up) {
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (c.isConsumed) break
                    if (!c.pressed) { up = true; open = valid(c.position); break }
                }
            }
            if (open) onOpen()
            if (open && !up) followHeldFinger(anchor, down.id, at)
        }
    }

internal suspend fun AwaitPointerEventScope.followHeldFinger(anchor: BlazeAnchor, id: PointerId, from: Offset, lights: Boolean = false) {
    var moved = false
    fun inWindow(p: Offset) = anchor.coordinates?.takeIf { it.isAttached }?.localToWindow(p)
    if (lights) anchor.resting = inWindow(from)
    try { while (true) {
        val c = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.firstOrNull { it.id == id } ?: break
        val cancelled = !c.pressed && c.isConsumed
        c.consume()
        if ((c.position - from).getDistance() > GlassMenuPress.HANDOFF * density) moved = true
        val at = inWindow(c.position)
        if (lights) anchor.resting = at.takeIf { c.pressed }
        if (moved && at != null) anchor.onHeldFinger?.invoke(if (cancelled) Offset.Unspecified else at, !c.pressed)
        if (!c.pressed) break
    } } finally { anchor.resting = null }
}

internal object GlassTap {
    const val MOVEMENT = 45f
    const val DURATION_MS = 750L
}
