package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.round

internal data class ControlPullFrame(
    val offset: Float,
    val share: Float,
    val speed: Float,
    val kick: Float,
    val opacity: Float,
    val weight: Float,
    val page: Float = 0f,
    val scrub: ControlScrubFrame = ControlScrubFrame.REST,
    val beyond: Boolean = false,
) {
    val pageScaleX get() = (1f - PAGE * share) * (1f - PAGE * speed)
    val pageScaleY get() = (1f + PAGE * share) * (1f + PAGE * speed)
    val tileScaleX get() = (1f - TILE * share) * (1f - TILE * speed) * (1f + kick)
    val tileScaleY get() = (1f + TILE * share) * (1f + TILE * speed) * (1f + kick)
    fun spread(row: Int) = spread(share, row)

    companion object {
        fun spread(share: Float, row: Int) = SPREAD * share * (row + 1)
        private const val PAGE = 0.03f
        private const val TILE = 0.05f
        private const val SPREAD = 15f
        val CLOSED = ControlPullFrame(-ControlCenterPull.WAY.toFloat(), 0f, 0f, 0f, 0f, 0f)
        val OPEN = ControlPullFrame(0f, 0f, 0f, 0f, 1f, 1f)
    }
}

internal class ControlCenterPull {
    private val way = GlassSpringTrack(-WAY)
    private val share = GlassSpringTrack(0.0)
    private val speed = GlassSpringTrack(0.0)
    private val kick = GlassSpringTrack(0.0)
    private val opacity = GlassSpringTrack(0.0)
    private val weight = GlassSpringTrack(0.0)
    private var time = Double.NaN
    private val pending = ArrayList<(Double) -> Unit>()
    var open = false
        private set
    var dragging = false
        private set
    private var progress = 0.0
    var reach = RUBBER
    private var visible = false
    private var beyond = false

    private val page = GlassSpringTrack(0.0)
    var pages = 1
    var pageHeight = 844.0
    var at = 0
        private set
    var turning = false
        private set
    private var turnedFrom = 0.0
    private var pageSpeed = 0.0

    fun turns(down: Boolean) = open && pages > 1 && !(down && at == 0 && (time.isNaN() || page.settled(time, 0.5)))

    fun grabPage() { turning = true; turnedFrom = Double.NaN }

    fun dragPage(travel: Double, velocity: Double) {
        pending += { t ->
            if (turnedFrom.isNaN()) turnedFrom = page.value(t)
            val end = (pages - 1) * pageHeight
            val x = turnedFrom - travel
            page.snap(when { x < 0 -> -rubber(-x, pageHeight); x > end -> end + rubber(x - end, pageHeight); else -> x })
            pageSpeed = -velocity
        }
    }

    fun releasePage(velocity: Double) {
        turning = false
        pending += { t ->
            val x = page.value(t) / pageHeight
            val to = when { velocity <= -TURN_VELOCITY -> floor(x) + 1; velocity >= TURN_VELOCITY -> kotlin.math.ceil(x) - 1; else -> round(x) }
            head(t, to.toInt(), -velocity)
        }
    }

    private val scrub = ControlScrub()

    fun touchSymbols(y: Double) { pending += { t -> scrub.touch(t, y, at, pages) } }

    fun reachesSymbols(travel: Double) = dragging && !open && pages > 1 && travel > HEIGHT

    fun takeOverSymbols(y: Double, velocity: Double) {
        release(velocity.coerceAtLeast(0.0))
        pending += { t -> scrub.takeOver(t, y, at, pages) }
    }

    fun moveOnSymbols(y: Double): Int {
        pending += { t -> scrub.move(t, y, at, pageHeight).let { if (it != at) jump(it) } }
        return at
    }

    fun releaseSymbols(y: Double, tap: Boolean) {
        pending += { t -> if (tap && !scrub.scrubbing) jump(ControlScrub.pageAt(y, pages, pageHeight)); scrub.release(t) }
    }

    private fun jump(to: Int) { at = to; page.snap(to * pageHeight) }

    fun resize(count: Int, height: Double) {
        pages = count.coerceAtLeast(1)
        pageHeight = height
        at = at.coerceIn(0, pages - 1)
        if (!turning && (time.isNaN() || page.settled(time, 0.5))) page.snap(at * pageHeight)
    }

    fun turnTo(to: Int) {
        val target = to.coerceAtLeast(0)
        if (!open && !dragging) {
            at = if (pages > 1) target.coerceIn(0, pages - 1) else target
            page.snap(at * pageHeight)
            return
        }
        pending += { t -> head(t, target, 0.0) }
    }

    fun snapClosed(): ControlPullFrame {
        open = false
        dragging = false
        turning = false
        progress = 0.0
        visible = false
        pending.clear()
        return rest()
    }

    private fun head(t: Double, to: Int, speed: Double) {
        at = to.coerceIn(0, pages - 1); pageSpeed = 0.0
        val within = page.value(t) in 0.0..(pages - 1) * pageHeight
        page.animate(t, at * pageHeight, PAGE_DAMPING, PAGE_RESPONSE, if (within) speed else 0.0)
    }

    fun goTo(open: Boolean) { if (!dragging && this.open != open) { this.open = open; pending += { t -> settle(t, open, null) } } }

    fun grab() { dragging = true; progress = if (open) 1.0 else 0.0 }

    fun drag(travel: Double) {
        if (!dragging) return
        val p = ((if (open) 1.0 else 0.0) + travel / HEIGHT).coerceAtLeast(0.0)
        progress = p
        pending += { t ->
            val c = min(p, 1.0)
            if (p > 1.0) beyond = true
            way.animate(t, -WAY + WAY * c + rubber((p - c) * WAY, reach), TRACKING_DAMPING, TRACKING_RESPONSE)
            show(t, p >= 1.0)
            weight.animate(t, c, WEIGHT_TRACKING.damping, WEIGHT_TRACKING.response)
        }
    }

    fun release(velocity: Double, seconds: Double = 1.0): Boolean {
        if (!dragging) return open
        dragging = false
        val opens = when {
            abs(velocity) >= DECIDING_VELOCITY -> velocity > 0
            open && velocity <= -FLICK_VELOCITY && seconds <= FLICK_TIME -> false
            open -> progress >= 1.0
            else -> floor(min(progress, 1.0) * (HEADER - STATUS_BAR) / (0.75 * STATUS_BAR)) >= 1.0
        }
        open = opens
        pending += { t -> settle(t, opens, velocity) }
        return opens
    }

    private fun settle(t: Double, open: Boolean, velocity: Double?) {
        val over = ((progress - 1.0) * WAY).coerceAtLeast(0.0)
        val stretched = rubber(over, reach) / reach
        val beyond = open && velocity != null && stretched > 0
        val damping = if (beyond) 0.8 - 0.3 * stretched else 0.7
        val response = if (beyond) 0.55 - 0.2 * stretched else 0.4
        var start: Double? = null
        if (open && velocity != null) {
            val expected = velocity * rubberSlope(over, reach) * WAY / HEIGHT
            if (way.velocity(t) <= 0.15 * expected) {
                start = expected
                kick.animate(t, 0.0, damping, response, startVelocity = 1.0)
            }
        }
        way.animate(t, if (open) 0.0 else -WAY, damping, response, start)
        show(t, open)
        val w = if (open) WEIGHT_OPEN else WEIGHT_CLOSE
        weight.animate(t, if (open) 1.0 else 0.0, w.damping, w.response)
        progress = if (open) 1.0 else 0.0
    }

    private fun show(t: Double, visible: Boolean) {
        if (visible == this.visible) return
        this.visible = visible
        val s = if (visible) OPACITY_OPEN else OPACITY_CLOSE
        opacity.animate(t, if (visible) 1.0 else 0.0, s.damping, s.response)
    }

    fun step(now: Double): ControlPullFrame {
        if (time.isNaN()) time = now
        pending.forEach { it(time) }; pending.clear()
        while (time < now - 1e-9) {
            val t = min(now, time + STEP)
            share.animate(t, (way.value(t) / reach).coerceIn(0.0, 1.0), 0.5, 0.44)
            speed.animate(t, round(((abs(way.velocity(t)) + abs(if (turning) pageSpeed else page.velocity(t))) / 1000.0).coerceAtMost(1.0) * 100) / 100, 0.75, 0.35)
            time = t
        }
        return ControlPullFrame(way.value(time).toFloat(), share.value(time).toFloat(), speed.value(time).toFloat(), kick.value(time).toFloat(),
            opacity.value(time).toFloat().coerceIn(0f, 1f), weight.value(time).toFloat().coerceIn(0f, 1f), page.value(time).toFloat(),
            scrub.frame(time), beyond)
    }

    val settled get() = !dragging && !turning && page.settled(time, 0.02) && pending.isEmpty() && !time.isNaN() && scrub.settled(time) && way.settled(time, 0.02) &&
        listOf(share, speed, kick, opacity, weight).all { it.settled(time) }

    fun rest(): ControlPullFrame {
        time = Double.NaN
        beyond = false
        way.snap(if (open) 0.0 else -WAY); opacity.snap(if (open) 1.0 else 0.0); weight.snap(if (open) 1.0 else 0.0)
        share.snap(0.0); speed.snap(0.0); kick.snap(0.0); scrub.rest()
        if (!open) at = 0
        page.snap(at * pageHeight)
        return (if (open) ControlPullFrame.OPEN else ControlPullFrame.CLOSED).copy(page = (at * pageHeight).toFloat())
    }

    companion object {
        const val HEIGHT = 87.3333
        const val WAY = 66.0
        const val RUBBER = 184.0
        const val WIDE_RUBBER = 24.0
        private const val HEADER = 116.0
        private const val STATUS_BAR = 50.0
        private const val DECIDING_VELOCITY = 1000.0
        private const val FLICK_VELOCITY = 600.0
        private const val FLICK_TIME = 0.2
        private const val TRACKING_DAMPING = 1.0
        private const val TRACKING_RESPONSE = 0.1
        private const val STEP = 1.0 / 240
        private const val TURN_VELOCITY = 300.0
        private const val PAGE_DAMPING = 0.84
        private const val PAGE_RESPONSE = 0.52
        private val WEIGHT_TRACKING = GlassControlCenterMotion.Spring.of(1754.61, 72.05)
        private val WEIGHT_OPEN = GlassControlCenterMotion.Spring.of(250.0, 22.0)
        private val WEIGHT_CLOSE = GlassControlCenterMotion.Spring.of(436.1, 41.8)
        private val OPACITY_OPEN = GlassControlCenterMotion.Spring.of(341.0237, 36.9337)
        private val OPACITY_CLOSE = GlassControlCenterMotion.Spring.of(408.0394, 40.4)

        fun rubber(x: Double, reach: Double = RUBBER) = if (x <= 0) 0.0 else (1 - 1 / (0.55 * x / reach + 1)) * reach
        private fun rubberSlope(x: Double, reach: Double = RUBBER) = if (x <= 0) 1.0 else 0.55 / (0.55 * x / reach + 1).let { it * it }
    }
}

/**
 * External controller for a [BlazeControlCenter]: feeds an external pull gesture (such as a system gesture hook or
 * custom edge handle) directly into the iOS pull springs, queries visibility and open-detail state, switches pages, and
 * collapses expanded panels or menus one level at a time.
 */
@Stable
class BlazeControlCenterState internal constructor() {
    internal val core = ControlCenterState()
    internal var collapseHandler: (() -> Boolean)? = null
    internal var hasDetailHandler: (() -> Boolean)? = null
    internal var resetDetailsHandler: (() -> Unit)? = null

    /** Whether any part of the control center is currently on screen, including while opening or closing springs run. */
    val isVisible: Boolean get() = core.shown

    /** Whether the control center is open and its pull and page springs are at rest. */
    val isSettledOpen: Boolean get() = core.open && !core.dragging && core.settled

    /** Index of the currently shown page (0-based). */
    val currentPage: Int get() = core.currentPage

    /** Whether a menu, expanded group, slider, card, media player, or edit mode is currently open inside. */
    val hasOpenDetail: Boolean get() = hasDetailHandler?.invoke() == true

    /** Starts an external pull gesture. Follow with [dragPull] and finish with [endPull]. */
    fun startPull() = core.grab()

    /** Moves an active external pull gesture; [travelDp] is the downward finger travel from touch-down in dp/pt. */
    fun dragPull(travelDp: Float) = core.drag(travelDp.toDouble())

    /**
     * Ends an active external pull gesture with downward [velocityDpPerSec] and gesture duration [seconds].
     * Returns whether the control center decided to stay open.
     */
    fun endPull(velocityDpPerSec: Float, seconds: Float = 1f): Boolean = core.release(velocityDpPerSec.toDouble(), seconds.toDouble())

    /**
     * Immediately hides the control center without running the closing spring (for screen-off, lock screen, or emergency hide).
     * If the app still presents it, `onDismissRequest` follows, as after a swipe.
     */
    fun snapClosed() {
        resetDetailsHandler?.invoke()
        core.snapClosed()
    }

    /** Switches to [page] (0-based). Calling this while closed opens directly on that page. */
    fun goToPage(page: Int) = core.turnTo(page)

    /**
     * Closes one open level inside the control center (menu, expanded module/slider/card, or editing).
     * Returns `true` if a level was closed, `false` if already at the top level.
     */
    fun collapseDetail(): Boolean = collapseHandler?.invoke() == true
}

/** Creates and remembers a [BlazeControlCenterState] for controlling a [BlazeControlCenter]. */
@Composable
fun rememberBlazeControlCenterState(): BlazeControlCenterState = remember { BlazeControlCenterState() }

@Stable
internal class ControlCenterState {
    val pull = ControlCenterPull()
    var frame by mutableStateOf(ControlPullFrame.CLOSED)
        private set
    var shown by mutableStateOf(false)
        private set
    var open by mutableStateOf(false)
        private set
    var settled by mutableStateOf(true)
        private set
    var currentPage by mutableIntStateOf(0)
        private set
    private var running by mutableStateOf(false)
    var decided by mutableStateOf<Boolean?>(null)
    var dragging by mutableStateOf(false)
        private set
    var press: ControlPress? = null
    var editing = false
    var editable = false
    var headerEnd = 0f
    var rise: () -> Float = { 0f }
    var plain: () -> Float = { 0f }

    private fun run() { shown = true; settled = false; running = true }

    fun goTo(open: Boolean) { if (open != pull.open && !pull.dragging) { pull.goTo(open); this.open = pull.open; run() } }
    fun grab() { pull.grab(); dragging = true; run() }
    fun drag(travel: Double) = pull.drag(travel)
    fun release(velocity: Double, seconds: Double): Boolean {
        dragging = false
        val opens = pull.release(velocity, seconds)
        open = opens
        decided = opens
        run()
        return opens
    }
    fun snapClosed() {
        dragging = false
        decided = false
        open = false
        frame = pull.snapClosed()
        currentPage = 0
        shown = false
        running = false
        settled = true
    }
    fun grabPage() { pull.grabPage(); dragging = true; run() }
    fun dragPage(travel: Double, velocity: Double) = pull.dragPage(travel, velocity)
    fun releasePage(velocity: Double) { dragging = false; pull.releasePage(velocity); run() }
    fun touchSymbols(y: Double) { pull.touchSymbols(y); run() }
    fun moveOnSymbols(y: Double) = pull.moveOnSymbols(y).also { currentPage = pull.at }
    var symbols: Rect? = null
    var onSymbolTurn: () -> Unit = {}
    private var symbolPage = 0
    fun pullOnSymbols(y: Double) {
        val page = ControlScrub.pageAt(y, pull.pages, pull.pageHeight)
        if (page != symbolPage) { symbolPage = page; onSymbolTurn() }
        moveOnSymbols(y)
    }
    fun continueOnSymbols(at: Offset, travel: Double, velocity: Double): Boolean {
        if (editing || symbols?.contains(at) != true || !pull.reachesSymbols(travel)) return false
        dragging = false
        symbolPage = pull.at
        pull.takeOverSymbols(at.y.toDouble(), velocity)
        pullOnSymbols(at.y.toDouble())
        open = pull.open
        decided = open
        run()
        return true
    }
    fun releaseSymbols(y: Double, tap: Boolean) { pull.releaseSymbols(y, tap); run() }
    fun turnTo(page: Int) {
        pull.turnTo(page)
        currentPage = pull.at
        if (shown || pull.open) run()
    }
    fun pages(count: Int, height: Float) {
        if (pull.pages == count && pull.pageHeight == height.toDouble()) return
        pull.resize(count, height.toDouble())
        currentPage = pull.at
        if (pull.at > 0) {
            if (!shown) frame = frame.copy(page = pull.at * height)
            else run()
        }
    }

    @Composable
    fun Run() { LaunchedEffect(this) { runFrames() } }

    suspend fun runFrames() {
        while (true) {
            snapshotFlow { running }.first { it }
            val start = withFrameNanos { it } / 1e9
            frame = pull.step(start)
            currentPage = pull.at
            do {
                val t = withFrameNanos { it } / 1e9
                frame = pull.step(GlassPresentationHold.seconds?.let { minOf(t, start + it) } ?: t)
                currentPage = pull.at
            } while (running && !pull.settled)
            if (!running) continue
            frame = pull.rest()
            open = pull.open
            currentPage = pull.at
            if (!pull.open) shown = false
            running = false
            settled = true
        }
    }
}

internal const val CONTROL_PAN_SLOP = 10f

internal suspend fun PointerInputScope.controlCenterPan(state: ControlCenterState, pass: PointerEventPass = PointerEventPass.Main,
    canClaim: (Offset) -> Boolean = { true }, header: (Offset) -> Boolean = { false }, starts: (Offset) -> Boolean) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = pass)
    if (!starts(down.position)) return@awaitEachGesture
    val onHeader = !state.editing && header(down.position)
    val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
    var last = down.position
    var movedAt = down.uptimeMillis
    var origin = Offset.Unspecified
    var since = 0L
    var held = false
    var turns = false
    var onSymbols = false
    try {
        while (true) {
            val c = awaitPointerEvent(pass).changes.firstOrNull { it.id == down.id } ?: break
            if (!held) {
                val d = c.position - down.position
                if (!c.pressed || c.isConsumed) break
                tracker.addAll(c)
                if (d.getDistance() < CONTROL_PAN_SLOP * density) continue
                if (onHeader && state.pull.at != 0) {
                    c.consume()
                    while (true) { val e = awaitPointerEvent(pass).changes.firstOrNull { it.id == down.id } ?: break; e.consume(); if (!e.pressed) break }
                    break
                }
                if (!onHeader && abs(d.y) <= abs(d.x) || !canClaim(d)) break
                val first = c.historical.firstOrNull { (it.position - down.position).getDistance() >= CONTROL_PAN_SLOP * density }
                origin = first?.position ?: c.position; since = first?.uptimeMillis ?: c.uptimeMillis; held = true
                turns = state.editing || !onHeader && state.pull.turns(down = d.y > 0)
                if (turns) state.grabPage() else state.grab()
                c.consume()
            } else {
                c.consume()
                if (onSymbols) {
                    if (!c.pressed) { held = false; state.releaseSymbols((c.position.y / density).toDouble(), tap = false); break }
                    state.pullOnSymbols((c.position.y / density).toDouble())
                    continue
                }
                if (!c.pressed) {
                    held = false
                    val v = if (c.uptimeMillis - movedAt > REST_MS) 0f else tracker.calculateVelocity().y
                    if (turns) state.releasePage((v / density).toDouble()) else state.release((v / density).toDouble(), (c.uptimeMillis - since) / 1000.0)
                    break
                }
                tracker.addAll(c)
                if (c.position != last) { last = c.position; movedAt = c.uptimeMillis }
                val travel = ((c.position.y - origin.y) / density).toDouble()
                if (turns) state.dragPage(travel, (tracker.calculateVelocity().y / density).toDouble()) else {
                    state.drag(travel)
                    onSymbols = state.continueOnSymbols(c.position / density, travel, (tracker.calculateVelocity().y / density).toDouble())
                }
            }
        }
    } finally {
        if (held) { if (onSymbols) state.releaseSymbols(0.0, tap = false) else if (turns) state.releasePage(0.0) else state.release(0.0, 1.0) }
    }
}

private fun VelocityTracker.addAll(c: PointerInputChange) {
    c.historical.forEach { addPosition(it.uptimeMillis, it.position) }
    addPosition(c.uptimeMillis, c.position)
}

private const val REST_MS = 50L
internal fun controlHeaderEnd(inset: Float, controls: Float) = min(inset + 69f, controls)

internal object ControlEdgeSwipe {
    private const val WAY = 100f
    private const val SPEED_SECONDS = 0.15f

    fun acts(way: Float, speed: Float = 0f) = way + SPEED_SECONDS * speed >= WAY

    fun starts(y: Float, height: Float, systemEdge: Float, density: Float) = y >= height - systemEdge - ZONE * density

    private const val ZONE = 44f
}

internal suspend fun PointerInputScope.controlEdgeSwipe(systemEdge: () -> Float, enabled: () -> Boolean, onSwipe: () -> Unit) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    if (!enabled() || !ControlEdgeSwipe.starts(down.position.y, size.height.toFloat(), systemEdge(), density)) return@awaitEachGesture
    val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
    var last = down.position
    var movedAt = down.uptimeMillis
    var held = false
    var done = false
    while (true) {
        val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
        val d = c.position - down.position
        if (!held) {
            if (!c.pressed || c.isConsumed) break
            tracker.addAll(c)
            last = c.position; movedAt = c.uptimeMillis
            if (d.getDistance() < CONTROL_PAN_SLOP * density) continue
            if (-d.y <= abs(d.x)) break
            held = true
        }
        if (c.isConsumed) break
        c.consume()
        if (!c.pressed) {
            val v = if (c.uptimeMillis - movedAt > REST_MS) 0f else tracker.calculateVelocity().y
            if (!done && ControlEdgeSwipe.acts(-d.y / density, -v / density)) onSwipe()
            break
        }
        if (c.position != last) { tracker.addAll(c); last = c.position; movedAt = c.uptimeMillis }
        if (!done && ControlEdgeSwipe.acts(-d.y / density)) { done = true; onSwipe() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun Modifier.pullsOpen(state: ControlCenterState, canStart: () -> Boolean): Modifier = composed {
    val top = WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout).getTop(LocalDensity.current)
    val canPull by rememberUpdatedState(canStart)
    pointerInput(state, top) {
        controlCenterPan(state, PointerEventPass.Initial, canClaim = { it.y > 0f && canPull() }) {
            canPull() && it.x > size.width * (if (size.width > size.height) 0.82f else 0.5f) && it.y < top + 44f * density
        }
    }
}
