
package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.modifier.modifierLocalConsumer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sign

/**
 * Deceleration rate after lifting a finger from a scroll view, like UIKit's `UIScrollView.DecelerationRate`.
 */
enum class BlazeScrollDecelerationRate(internal val factor: Double) {
    /** Standard scroll deceleration rate (0.998 per ms), for lists and pages. */
    Normal(IosScrollBounce.decelerationRateNormal),
    /** Fast scroll deceleration rate (0.99 per ms), for pagers, sheets, and pickers. */
    Fast(IosScrollBounce.decelerationRateFast),
}

internal object IosScrollBounce {
    const val coefficient = 0.55
    const val decelerationRateNormal = 0.998
    const val decelerationRateFast = 0.99
    const val decelerationFactor = decelerationRateNormal
    val decelerationLn = ln(decelerationFactor)
    const val bounceLn = -0.01005
    const val restPt = 0.5
    const val stepMs = 1000.0 / 60.0
    const val minFlingSpeedSqPtPerMs = 0.0625
    const val stopSpeedSqPtPerMs = 0.0001
    const val stopVelocityPtPerMs = 0.01
    const val panCurrentWeight = 0.2
    const val panPreviousWeight = 0.8
    const val minVelocitySampleDtMs = 1.0
    const val scrollCurrentWeight = 0.25
    const val scrollPreviousWeight = 0.75
    const val preventChildTapMinDurationMs = 1000.0
    const val preventChildTapSpeedPtPerMs = 0.5
    const val fastScrollTriggerSpeedSqPtPerMs = 0.36
    const val fastScrollResetSpeedSqPtPerMs = 0.0169
    const val fastScrollDistanceScalePt = 240.0
    const val fastScrollMaxStepScale = 0.9
    const val fastScrollMaxFactor = 16.0
    const val staleHoldMs = 100.0
    const val fastScrollInactivityMs = 1500.0

    @JvmStatic var trace: ((String) -> Unit)? = null

    fun e(x: Double): Double = if (x < -0.5) exp(x) else 1.0 + x * (1.0 + x / 2.0)

    fun rubberBand(pullPt: Double, dimensionPt: Double): Double {
        if (dimensionPt <= 0.0) return 0.0
        return (1.0 - 1.0 / (abs(pullPt) * coefficient / dimensionPt + 1.0)) * dimensionPt * sign(pullPt)
    }

    fun pullFor(shownPt: Double, dimensionPt: Double): Double {
        val s = abs(shownPt).coerceAtMost(dimensionPt * 0.999)
        if (dimensionPt <= 0.0 || s == 0.0) return 0.0
        return (1.0 / (1.0 - s / dimensionPt) - 1.0) * dimensionPt / coefficient * sign(shownPt)
    }

    fun decelerationDistance(
        velocityPtPerMs: Double,
        dtMs: Double,
        decelerationRate: Double = decelerationFactor,
    ): Double {
        val lnU = if (decelerationRate == decelerationFactor) decelerationLn else ln(decelerationRate)
        return velocityPtPerMs * decelerationRate * (1.0 - e(lnU * dtMs)) / (1.0 - decelerationRate)
    }

    fun bounceStep(
        shownPt: Double,
        velocityPtPerMs: Double,
        dtMs: Double,
        decelerationRate: Double = decelerationFactor,
    ): Pair<Double, Double> {
        val lnU = if (decelerationRate == decelerationFactor) decelerationLn else ln(decelerationRate)
        val e1 = e(lnU * dtMs)
        val e2 = e(bounceLn * dtMs)
        val shown = e2 * shownPt + decelerationRate * e2 * velocityPtPerMs * (1.0 - e1) / (1.0 - decelerationRate)
        return shown to e1 * e2 * velocityPtPerMs
    }
}

internal class IosScrollBridge {
    var lastEdgeRestMs: Double = 0.0
    var lastEdgeHitNanos: Long = 0L
    var isFlinging: Boolean = false
    var activeFlingSpeedPtPerMs: Double = 0.0
    var activeFlingStartNanos: Long = 0L
    val flingRemainingPt = androidx.compose.runtime.mutableStateOf<Float?>(null)
    var lastPanUpdateMs: Double = 0.0
    val fastScroll = IosFastScrollState()

    fun recordEdgeHit(restMs: Double, nowNanos: Long) {
        lastEdgeRestMs = restMs
        lastEdgeHitNanos = nowNanos
        fastScroll.reset()
    }

    fun consumeEdgeRest(nowNanos: Long): Pair<Double, Long> {
        return if (nowNanos - lastEdgeHitNanos < 50_000_000L && lastEdgeRestMs > 0.0) {
            val rest = lastEdgeRestMs
            val hit = lastEdgeHitNanos
            lastEdgeRestMs = 0.0
            rest to hit
        } else {
            0.0 to nowNanos
        }
    }

    fun shouldPreventChildTap(nowNanos: Long): Boolean {
        if (!isFlinging) return false
        val elapsedMs = (nowNanos - activeFlingStartNanos) / 1e6
        return elapsedMs <= IosScrollBounce.preventChildTapMinDurationMs ||
            activeFlingSpeedPtPerMs >= IosScrollBounce.preventChildTapSpeedPtPerMs
    }
}

internal class IosFastScrollState {
    var count: Int = 0
        private set
    var velocityScaleFactor: Double = 1.0
        private set
    private var direction: Int = 0
    private var lastTriggerTimeMs: Double = 0.0
    private var dragBaseFactor: Double = 1.0
    private var dragAccumulatedPt: Double = 0.0

    fun reset() {
        count = 0
        direction = 0
        velocityScaleFactor = 1.0
        dragBaseFactor = 1.0
        dragAccumulatedPt = 0.0
    }

    fun onDragStart(timeMs: Double) {
        if (count > 0 && (timeMs - lastTriggerTimeMs) > IosScrollBounce.fastScrollInactivityMs) {
            reset()
        }
        dragBaseFactor = velocityScaleFactor
        dragAccumulatedPt = 0.0
    }

    fun onDragUpdate(deltaPt: Double, speedSqPtPerMs: Double, inOverscroll: Boolean) {
        if (inOverscroll) {
            reset()
            return
        }
        if (deltaPt == 0.0) return
        val dir = sign(deltaPt).toInt()
        if (direction != 0 && dir != direction) {
            reset()
            return
        }
        if (speedSqPtPerMs > 0.0 && speedSqPtPerMs < IosScrollBounce.fastScrollResetSpeedSqPtPerMs) {
            reset()
            return
        }
        if (count >= 3) {
            dragAccumulatedPt += abs(deltaPt)
            val stepMult = 1.0 + (count - 3) * 0.5
            val distTerm = min(IosScrollBounce.fastScrollMaxStepScale, dragAccumulatedPt / IosScrollBounce.fastScrollDistanceScalePt)
            velocityScaleFactor = min(IosScrollBounce.fastScrollMaxFactor, dragBaseFactor + stepMult * distTerm)
        }
    }

    fun onRelease(velocityPtPerMs: Double, inOverscroll: Boolean, timeMs: Double) {
        if (inOverscroll) {
            reset()
            return
        }
        val speedSq = velocityPtPerMs * velocityPtPerMs
        if (speedSq >= IosScrollBounce.fastScrollTriggerSpeedSqPtPerMs) {
            val dir = sign(velocityPtPerMs).toInt()
            if ((direction != 0 && dir != direction) || (count > 0 && (timeMs - lastTriggerTimeMs) > IosScrollBounce.fastScrollInactivityMs)) {
                reset()
            }
            direction = dir
            count++
            lastTriggerTimeMs = timeMs
        } else {
            reset()
        }
    }
}

internal class IosScrollVelocityTracker {
    private var hasLastPos = false
    private var lastX = 0.0
    private var lastY = 0.0
    var lastTimeMs: Double = 0.0
        private set

    private var curDx = 0.0
    private var curDy = 0.0
    private var curDtMs = 0.0
    private var prevDx = 0.0
    private var prevDy = 0.0
    private var prevDtMs = 0.0

    private var curScrollVx = 0.0
    private var curScrollVy = 0.0
    private var prevScrollVx = 0.0
    private var prevScrollVy = 0.0

    var hasSamples: Boolean = false
        private set

    fun reset() {
        hasLastPos = false
        hasSamples = false
        curDx = 0.0; curDy = 0.0; curDtMs = 0.0
        prevDx = 0.0; prevDy = 0.0; prevDtMs = 0.0
        curScrollVx = 0.0; curScrollVy = 0.0
        prevScrollVx = 0.0; prevScrollVy = 0.0
    }

    fun rebase(xPt: Double, yPt: Double, timeMs: Double = lastTimeMs) {
        if (hasLastPos && (timeMs - lastTimeMs) > IosScrollBounce.staleHoldMs) {
            reset()
        }
        lastX = xPt
        lastY = yPt
        lastTimeMs = timeMs
        hasLastPos = true
    }

    fun addPosition(xPt: Double, yPt: Double, timeMs: Double) {
        if (!hasLastPos) {
            lastX = xPt; lastY = yPt; lastTimeMs = timeMs
            hasLastPos = true
            return
        }
        val dtMs = timeMs - lastTimeMs
        if (dtMs <= 0.0) return
        prevDx = curDx; prevDy = curDy; prevDtMs = curDtMs
        curDx = xPt - lastX; curDy = yPt - lastY; curDtMs = dtMs
        lastX = xPt; lastY = yPt; lastTimeMs = timeMs
        hasSamples = true

        val (pvx, pvy) = panVelocity()
        prevScrollVx = curScrollVx; prevScrollVy = curScrollVy
        curScrollVx = pvx; curScrollVy = pvy
    }

    fun panVelocity(): Pair<Double, Double> {
        val cvx = if (curDtMs >= IosScrollBounce.minVelocitySampleDtMs) curDx / curDtMs else 0.0
        val cvy = if (curDtMs >= IosScrollBounce.minVelocitySampleDtMs) curDy / curDtMs else 0.0
        if (prevDtMs > 1e-4) {
            val pvx = if (prevDtMs >= IosScrollBounce.minVelocitySampleDtMs) prevDx / prevDtMs else 0.0
            val pvy = if (prevDtMs >= IosScrollBounce.minVelocitySampleDtMs) prevDy / prevDtMs else 0.0
            return (IosScrollBounce.panCurrentWeight * cvx + IosScrollBounce.panPreviousWeight * pvx) to
                (IosScrollBounce.panCurrentWeight * cvy + IosScrollBounce.panPreviousWeight * pvy)
        }
        return cvx to cvy
    }

    fun releaseVelocity(inOverscroll: Boolean, upTimeMs: Double = lastTimeMs): Pair<Double, Double> {
        if (!hasSamples || (upTimeMs - lastTimeMs) > IosScrollBounce.staleHoldMs) {
            return 0.0 to 0.0
        }
        val (pvx, pvy) = panVelocity()
        val cx = if (pvx == 0.0 && pvy == 0.0) 0.0 else curScrollVx
        val cy = if (pvx == 0.0 && pvy == 0.0) 0.0 else curScrollVy
        val vx: Double
        val vy: Double
        if (prevScrollVx != 0.0 || prevScrollVy != 0.0) {
            vx = IosScrollBounce.scrollCurrentWeight * cx + IosScrollBounce.scrollPreviousWeight * prevScrollVx
            vy = IosScrollBounce.scrollCurrentWeight * cy + IosScrollBounce.scrollPreviousWeight * prevScrollVy
        } else {
            vx = cx
            vy = cy
        }
        if (!inOverscroll && vx * vx + vy * vy < IosScrollBounce.minFlingSpeedSqPtPerMs) {
            return 0.0 to 0.0
        }
        return vx to vy
    }
}

/**
 * The iOS deceleration inside the content. Returns the velocity left when the content reaches its edge. Pass the paired
 * [overscrollEffect] so edge split-frame timing, fast-scroll boost and catch-in-flight child-tap suppression stay
 * isolated per scroll container.
 */
class BlazeFlingBehavior(
    private val density: Density,
    private val overscrollEffect: BlazeOverscrollEffect? = null,
    private val decelerationRate: Double = IosScrollBounce.decelerationRateNormal,
) : FlingBehavior {
    private val bridge: IosScrollBridge = overscrollEffect?.bridge ?: IosScrollBridge()
    private val lnU = if (decelerationRate == IosScrollBounce.decelerationFactor) {
        IosScrollBounce.decelerationLn
    } else {
        ln(decelerationRate)
    }

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val pxPerPt = density.density
        var v = initialVelocity / pxPerPt / 1000.0
        val scale = bridge.fastScroll.velocityScaleFactor
        val still = abs(v) <= IosScrollBounce.stopVelocityPtPerMs
        val snap = overscrollEffect?.contentDetentTarget(if (still) 0.0 else remainingPt(v, scale).toDouble())
        if (snap != null) return glide(snap, if (still) 0.0 else v * scale, pxPerPt)
        val targetProvider = overscrollEffect?.scrollTargetProvider
        val currentPt = overscrollEffect?.contentOffsetPt?.invoke()
        if (targetProvider != null && currentPt != null) {
            val projectedAbs = currentPt + (if (still) 0.0 else remainingPt(v, scale).toDouble())
            val target = targetProvider(
                currentPt, projectedAbs, v * scale,
                overscrollEffect.dragStartOffsetPt, overscrollEffect.containerSizePt())
            IosScrollBounce.trace?.invoke(
                "target current=%.2f projected=%.2f v=%.4f start=%.2f container=%.2f target=%s".format(
                    currentPt, projectedAbs, v * scale, overscrollEffect.dragStartOffsetPt,
                    overscrollEffect.containerSizePt(), target?.offsetPt))
            if (target != null) {
                val dist = target.offsetPt - currentPt
                if (abs(dist) < 0.5) return 0f
                return glide(dist, if (still) 0.0 else v * scale, pxPerPt, target.remainingPt)
            }
        }
        if (still) return 0f

        bridge.isFlinging = true
        bridge.activeFlingStartNanos = System.nanoTime()
        bridge.activeFlingSpeedPtPerMs = abs(v) * scale
        bridge.flingRemainingPt.value = remainingPt(v, scale)
        try {
            var last = withInfiniteAnimationFrameNanos { it }
            val firstDt = IosScrollBounce.stepMs
            val firstRem = stepOnce(v, firstDt, scale, pxPerPt, last)
            if (firstRem != null) return firstRem
            v *= IosScrollBounce.e(lnU * firstDt)
            bridge.activeFlingSpeedPtPerMs = abs(v) * scale
            bridge.flingRemainingPt.value = remainingPt(v, scale)

            while (abs(v) > IosScrollBounce.stopVelocityPtPerMs) {
                val now = withInfiniteAnimationFrameNanos { it }
                val dt = ((now - last) / 1e6).coerceIn(1.0, 50.0)
                last = now
                val rem = stepOnce(v, dt, scale, pxPerPt, now)
                if (rem != null) return rem
                v *= IosScrollBounce.e(lnU * dt)
                bridge.activeFlingSpeedPtPerMs = abs(v) * scale
                bridge.flingRemainingPt.value = remainingPt(v, scale)
            }
            return 0f
        } finally {
            bridge.isFlinging = false
            bridge.activeFlingSpeedPtPerMs = 0.0
            bridge.flingRemainingPt.value = null
        }
    }

    private suspend fun ScrollScope.glide(distancePt: Double, velocityPtPerMs: Double, pxPerPt: Float,
        remainingPt: (() -> Double)? = null): Float {
        val tick = IosScrollBounce.stepMs
        var x = -distancePt
        var v = velocityPtPerMs
        var (nx, nv) = IosScrollBounce.bounceStep(x, v, tick, decelerationRate)
        var shown = x
        bridge.isFlinging = true
        bridge.activeFlingStartNanos = System.nanoTime()
        try {
            var phase = 0.0
            var last = withInfiniteAnimationFrameNanos { it }
            while (true) {
                val now = withInfiniteAnimationFrameNanos { it }
                phase += ((now - last) / 1e6).coerceIn(0.0, 4.0 * tick)
                last = now
                var done = false
                while (phase >= tick) {
                    phase -= tick
                    x = nx; v = nv
                    if (abs(x) < IosScrollBounce.restPt && v * v < IosScrollBounce.stopSpeedSqPtPerMs) { x = 0.0; done = true; break }
                    IosScrollBounce.bounceStep(x, v, tick, decelerationRate).let { nx = it.first; nv = it.second }
                }
                val at = if (done) 0.0 else x + (nx - x) * phase / tick
                val want = ((at - shown) * pxPerPt).toFloat()
                val got = scrollBy(want)
                shown += got / pxPerPt
                IosScrollBounce.trace?.invoke("glide x=%.2f v=%.4f".format(shown, v))
                if (abs(got - want) > 0.5f) return 0f
                if (remainingPt != null) {
                    val drift = -remainingPt() - shown
                    if (abs(drift) * pxPerPt > 1.0) {
                        x += drift; nx += drift; shown += drift
                        if (done && abs(x) >= IosScrollBounce.restPt) {
                            IosScrollBounce.bounceStep(x, v, tick, decelerationRate).let { nx = it.first; nv = it.second }
                            done = false
                        } else if (done) scrollBy((-shown * pxPerPt).toFloat())
                    }
                }
                if (done) return 0f
            }
        } finally {
            bridge.isFlinging = false
        }
    }

    private fun remainingPt(v: Double, scale: Double): Float =
        (scale * v * decelerationRate / (1.0 - decelerationRate)).toFloat()

    private fun ScrollScope.stepOnce(
        v: Double,
        dt: Double,
        scale: Double,
        pxPerPt: Float,
        frameNanos: Long,
    ): Float? {
        val want = scale * IosScrollBounce.decelerationDistance(v, dt, decelerationRate) * pxPerPt
        val got = overscrollEffect?.lazySource?.moveBy(this, want.toFloat()) ?: scrollBy(want.toFloat())
        IosScrollBounce.trace?.invoke("fling dt=%.2f v=%.4f s=%.2f want=%.1f got=%.1f".format(dt, v, scale, want, got))
        val unconsumed = abs(want - got)
        val hitEdge = abs(want) > 1e-4 && (unconsumed > 0.5 || (abs(got) < abs(want) * 0.9 && unconsumed > 0.05))
        if (hitEdge) {
            val part = (got / want).coerceIn(0.0, 1.0)
            bridge.recordEdgeHit(dt * (1.0 - part), frameNanos)
            return (v * IosScrollBounce.e(lnU * dt * part) * 1000.0 * pxPerPt).toFloat()
        }
        return null
    }
}

/**
 * Use with [BlazeFlingBehavior] (sharing this effect instance) so the fling inside the content decelerates
 * and hands off to the bounce like UIKit.
 *
 * [canOverscroll] can block overscroll along a given pull direction (e.g. top edge of a sheet list owned by the sheet).
 * [scrollState] + [orientation] optionally enable multi-touch scrolling inside content, exact [alwaysBounce]
 * behavior on short content, and seamless inward-fling handoff when catching a bounce in flight.
 */
class BlazeOverscrollEffect(
    private val density: Density,
    private val canOverscroll: (Offset) -> Boolean = { true },
    private val scrollState: ScrollableState? = null,
    private val orientation: Orientation = Orientation.Vertical,
    private val bounces: Boolean = true,
    private val alwaysBounceVertical: Boolean = true,
    private val alwaysBounceHorizontal: Boolean = true,
    private val decelerationRate: Double = IosScrollBounce.decelerationRateNormal,
) : OverscrollEffect {
    internal val bridge = IosScrollBridge()

    private val pxPerPt get() = density.density
    private var pullX = 0.0
    private var pullY = 0.0
    private val shownX = mutableFloatStateOf(0f)
    private val shownY = mutableFloatStateOf(0f)
    private var widthPt = 0.0
    private var heightPt = 0.0
    private var bounceCount = 0
    private val bouncing: Boolean get() = bounceCount > 0
    private var touchGeneration = 0
    private var detachedBounce = false
    private var fingerDown = false
    private var caughtInFlight = false
    private var caughtAndMoved = false
    private var catchTotalMovePt = 0.0
    private var composeDragStartedInGesture = false
    private var preventChildTapInGesture = false
    private var pendingCatchDelta = Offset.Zero
    private var pendingFitDelta = Offset.Zero
    private val activePointers = LinkedHashMap<PointerId, Offset>()
    private var lastCentroidPt = Offset.Unspecified
    private var pendingCentroidDelta = Offset.Zero
    private var multiTouchEvent = false
    private var panBegan = false
    private var panStartPt = Offset.Unspecified
    private var releasedWithoutPan = false
    private var dropNextDelta = false
    private var lastUpTimeMs = 0.0
    private var coordinates: LayoutCoordinates? = null
    private val velocityTracker = IosScrollVelocityTracker()
    private var settleJob: Job? = null

    internal var detents: ScrollDetents? = null
    internal var contentOffsetPt: (() -> Double)? = null
    internal var scrollTargetProvider: ScrollTargetProvider? = null
    internal var lazySource: LazyScrollSource? = null
    internal var rightToLeft = false
    private fun scrollDelta(finger: Float): Float = if (rightToLeft) finger else -finger
    internal var dragStartOffsetPt: Double = 0.0
    internal fun containerSizePt(): Double = if (orientation == Orientation.Vertical) heightPt else widthPt
    private val zoneActive = androidx.compose.runtime.mutableStateOf(false)

    private fun revealable(): Double =
        if (orientation != Orientation.Vertical) 0.0 else (detents?.revealable?.invoke() ?: 0f).toDouble().coerceAtLeast(0.0)

    private val restingOpen: Boolean get() = detents?.open == true && !zoneActive.value

    private fun yNow(): Double = if (restingOpen) revealable() else shownY.floatValue.toDouble()

    private fun wakeZone() {
        if (!restingOpen) return
        shownY.floatValue = revealable().toFloat()
        zoneActive.value = true
    }

    internal var refreshDrag: RefreshDrag? = null

    private fun updateZoneAfterDrag() {
        refreshDrag?.observe(overscrollYPt, heightPt.toFloat())
        if (revealable() <= 0.0 && !zoneActive.value) return
        if (pullY > 0.0) zoneActive.value = true
        else if (zoneActive.value) {
            zoneActive.value = false
            detents?.open = false
        }
    }

    /** Current horizontal overscroll displacement in pt (+ = pulled right past left edge). Observable in Compose. */
    val overscrollXPt: Float get() = shownX.floatValue
    /**
     * Current vertical overscroll displacement in pt (+ = pulled down past top edge). Observable in Compose. A revealable
     * area above the top (see [revealedTopPt]) belongs to the content and is not counted here.
     */
    val overscrollYPt: Float get() {
        val y = yNow()
        return (if (y > 0.0) y - minOf(y, revealable()) else y).toFloat()
    }
    /** Current 2D overscroll displacement in pt. Observable in Compose. */
    val overscrollOffsetPt: Offset get() = Offset(shownX.floatValue, overscrollYPt)
    internal val revealedTopPt: Float get() = yNow().let { if (it > 0.0) minOf(it, revealable()) else 0.0 }.toFloat()

    internal var scrubbing = false

    internal fun setScrubOverscrollY(yPt: Double) {
        if (!detachedBounce) settleJob?.cancel()
        detachedBounce = false
        pullY = 0.0
        setShown(shownX.floatValue.toDouble(), yPt)
    }

    internal suspend fun releaseScrub(vyPtPerMs: Double) {
        try {
            if (shownY.floatValue != 0f) {
                runBounce(0.0, vyPtPerMs, null, 0.0, System.nanoTime())
                return
            }
            if (abs(vyPtPerMs) <= IosScrollBounce.stopVelocityPtPerMs) return
            val fling = fallbackPerformFling() ?: return
            val v = toComposeVelocity(0.0, vyPtPerMs)
            val left = (v - fling(v)).y / pxPerPt / 1000.0
            if (left == 0.0 || !axisAllowsBounce(isVertical = true) || !canOverscroll(Offset(0f, left.toFloat()))) return
            val now = System.nanoTime()
            val (rest, hitNanos) = bridge.consumeEdgeRest(now)
            runBounce(0.0, left, fling, rest, if (rest > 0.0) hitNanos else now)
        } finally {
            scrubbing = false
        }
    }

    private fun hasOverscroll(): Boolean = shownX.floatValue != 0f || (!restingOpen && shownY.floatValue != 0f)
    private val shownActive = androidx.compose.runtime.mutableStateOf(false)
    private fun setShown(xPt: Double, yPt: Double) {
        shownX.floatValue = xPt.toFloat()
        shownY.floatValue = yPt.toFloat()
        val active = xPt != 0.0 || yPt != 0.0
        if (shownActive.value != active) shownActive.value = active
    }

    private fun axisAllowsBounce(isVertical: Boolean): Boolean {
        if (!bounces) return false
        val always = if (isVertical) alwaysBounceVertical else alwaysBounceHorizontal
        if (always) return true
        val state = scrollState ?: return true
        val matchesAxis = (isVertical && orientation == Orientation.Vertical) ||
            (!isVertical && orientation == Orientation.Horizontal)
        if (!matchesAxis) return false
        return state.canScrollForward || state.canScrollBackward
    }

    private fun contentFits(): Boolean {
        val state = scrollState ?: return false
        return !state.canScrollForward && !state.canScrollBackward
    }

    override val isInProgress: Boolean get() = hasOverscroll() || bouncing

    override fun applyToScroll(delta: Offset, source: NestedScrollSource, performScroll: (Offset) -> Offset): Offset {
        if (source != NestedScrollSource.UserInput) {
            return if (!hasOverscroll() || detachedBounce) performScroll(delta) else delta
        }
        composeDragStartedInGesture = true
        pendingCatchDelta = Offset.Zero
        wakeZone()
        if (dropNextDelta) {
            dropNextDelta = false
            return Offset.Zero
        }
        if (fingerDown && !panBegan) {
            checkPanBegin(vertical = if (scrollState != null) orientation == Orientation.Vertical else abs(delta.y) >= abs(delta.x))
            return Offset.Zero
        }

        var dx: Double
        var dy: Double
        if (multiTouchEvent) {
            val cd = pendingCentroidDelta
            pendingCentroidDelta = Offset.Zero
            dx = if (delta.x != 0f || pullX != 0.0 || shownX.floatValue != 0f) cd.x.toDouble() else 0.0
            dy = if (delta.y != 0f || pullY != 0.0 || shownY.floatValue != 0f) cd.y.toDouble() else 0.0
        } else {
            pendingCentroidDelta = Offset.Zero
            dx = delta.x / pxPerPt.toDouble()
            dy = delta.y / pxPerPt.toDouble()
        }
        val origDx = dx
        val origDy = dy
        var consumedX = 0.0
        var consumedY = 0.0

        val blockedX = dx != 0.0 && (!axisAllowsBounce(isVertical = false) || !canOverscroll(Offset(dx.toFloat(), 0f)))
        val blockedY = dy != 0.0 && (!axisAllowsBounce(isVertical = true) || !canOverscroll(Offset(0f, dy.toFloat())))
        val detachX = blockedX && (detachedBounce || shownX.floatValue == 0f || sign(dx) == sign(shownX.floatValue.toDouble()))
        val detachY = blockedY && (detachedBounce || shownY.floatValue == 0f || sign(dy) == sign(shownY.floatValue.toDouble()))

        if (detachX || detachY) {
            if (detachX) pullX = 0.0
            if (detachY) pullY = 0.0
            if ((detachX && shownX.floatValue != 0f) || (detachY && shownY.floatValue != 0f)) {
                detachedBounce = true
                if (settleJob?.isActive != true) launchDetachedSettle()
            }
        } else {
            detachedBounce = false
            settleJob?.cancel()
        }

        if (!detachX && pullX == 0.0 && shownX.floatValue != 0f) pullX = IosScrollBounce.pullFor(shownX.floatValue.toDouble(), widthPt)
        if (!detachY && pullY == 0.0 && shownY.floatValue != 0f) pullY = revealablePull(shownY.floatValue.toDouble(), revealable(), heightPt)

        if (pullX != 0.0 && dx != 0.0 && sign(dx) != sign(pullX)) {
            val back = if (abs(dx) > abs(pullX)) -pullX else dx
            pullX += back; dx -= back; consumedX += back
        }
        if (pullY != 0.0 && dy != 0.0 && sign(dy) != sign(pullY)) {
            val back = if (abs(dy) > abs(pullY)) -pullY else dy
            pullY += back; dy -= back; consumedY += back
        }

        val scrollDx = if (pullX == 0.0) dx else 0.0
        val scrollDy = if (pullY == 0.0) dy else 0.0
        if (scrollDx != 0.0 || scrollDy != 0.0) {
            val consumed = performScroll(Offset((scrollDx * pxPerPt).toFloat(), (scrollDy * pxPerPt).toFloat()))
            val cx = consumed.x / pxPerPt.toDouble()
            val cy = consumed.y / pxPerPt.toDouble()
            if (pullX == 0.0) { dx -= cx; consumedX += cx }
            if (pullY == 0.0) { dy -= cy; consumedY += cy }
        }

        if (!detachX && abs(dx) > 1e-6 && (pullX != 0.0 || (axisAllowsBounce(isVertical = false) && canOverscroll(Offset(dx.toFloat(), 0f))))) {
            pullX += dx
            consumedX += dx
        }
        if (!detachY && abs(dy) > 1e-6 && (pullY != 0.0 || (axisAllowsBounce(isVertical = true) && canOverscroll(Offset(0f, dy.toFloat()))))) {
            pullY += dy
            consumedY += dy
        }

        if (!detachedBounce) {
            setShown(
                IosScrollBounce.rubberBand(pullX, widthPt),
                revealableShown(pullY, revealable(), heightPt),
            )
            updateZoneAfterDrag()
        }

        val (pvx, pvy) = velocityTracker.panVelocity()
        val axisDelta = when {
            scrollState != null -> if (orientation == Orientation.Vertical) origDy else origDx
            abs(origDy) >= abs(origDx) -> origDy
            else -> origDx
        }
        bridge.fastScroll.onDragUpdate(axisDelta, pvx * pvx + pvy * pvy, hasOverscroll())

        val outX = if (multiTouchEvent && origDx != 0.0) delta.x * (consumedX / origDx).toFloat() else (consumedX * pxPerPt).toFloat()
        val outY = if (multiTouchEvent && origDy != 0.0) delta.y * (consumedY / origDy).toFloat() else (consumedY * pxPerPt).toFloat()
        return Offset(outX, outY)
    }

    private fun checkPanBegin(vertical: Boolean) {
        if (panBegan || !panStartPt.isSpecified || !lastCentroidPt.isSpecified) return
        val t = lastCentroidPt - panStartPt
        if (uikitPanShouldBegin(t.x, t.y, vertical)) panBegan = true
    }

    private fun checkPanBeginOnMove() {
        if (panBegan || scrollState == null) return
        checkPanBegin(orientation == Orientation.Vertical)
        if (panBegan && composeDragStartedInGesture) dropNextDelta = true
    }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        if (releasedWithoutPan && !hasOverscroll() && !bouncing) {
            releasedWithoutPan = false
            return
        }
        val ownsOverscroll = !detachedBounce && (
            pullX != 0.0 || pullY != 0.0 ||
                (hasOverscroll() && canOverscroll(Offset(shownX.floatValue, shownY.floatValue)))
            )
        if (!detachedBounce) settleJob?.cancel()
        val (vxInit, vyInit) = resolveReleaseVelocity(velocity, ownsOverscroll)
        pullX = 0.0
        pullY = 0.0
        IosScrollBounce.trace?.invoke(
            "release shown=%.2f,%.2f v=%.4f,%.4f own=%s".format(shownX.floatValue, shownY.floatValue, vxInit, vyInit, ownsOverscroll)
        )

        val axisReleaseV = when {
            scrollState != null -> if (orientation == Orientation.Vertical) vyInit else vxInit
            abs(vyInit) >= abs(vxInit) -> vyInit
            else -> vxInit
        }
        bridge.fastScroll.onRelease(axisReleaseV, ownsOverscroll, lastUpTimeMs)

        var vx = vxInit
        var vy = vyInit
        var edgeRestMs = 0.0
        var startNanos = System.nanoTime()

        if (!ownsOverscroll) {
            val pass = toComposeVelocity(vx, vy)
            val left = pass - performFling(pass)
            vx = left.x / pxPerPt / 1000.0
            vy = left.y / pxPerPt / 1000.0
            val now = System.nanoTime()
            val (rest, hitNanos) = bridge.consumeEdgeRest(now)
            edgeRestMs = rest
            startNanos = if (rest > 0.0) hitNanos else now
            IosScrollBounce.trace?.invoke("edge v=%.4f,%.4f rest=%.2f".format(vx, vy, edgeRestMs))
            if (vx != 0.0 && (!axisAllowsBounce(isVertical = false) || !canOverscroll(Offset(vx.toFloat(), 0f)))) vx = 0.0
            if (vy != 0.0 && (!axisAllowsBounce(isVertical = true) || !canOverscroll(Offset(0f, vy.toFloat())))) vy = 0.0
            if (vx == 0.0 && vy == 0.0) {
                if (hasOverscroll()) {
                    if (detachedBounce) {
                        if (settleJob?.isActive != true) launchDetachedSettle()
                    } else {
                        runBounce(0.0, 0.0, performFling, 0.0, System.nanoTime())
                    }
                }
                return
            }
            detachedBounce = false
        }

        runBounce(vx, vy, performFling, edgeRestMs, startNanos)
    }

    private fun resolveReleaseVelocity(composeVelocity: Velocity, inOverscroll: Boolean): Pair<Double, Double> {
        if (caughtInFlight && !caughtAndMoved) {
            return 0.0 to 0.0
        }
        if (velocityTracker.hasSamples) {
            val (tvx, tvy) = velocityTracker.releaseVelocity(inOverscroll, lastUpTimeMs)
            val vx = if (shownX.floatValue != 0f || composeVelocity.x != 0f) tvx else 0.0
            val vy = if (shownY.floatValue != 0f || composeVelocity.y != 0f) tvy else 0.0
            return vx to vy
        }
        val vx = composeVelocity.x / pxPerPt / 1000.0
        val vy = composeVelocity.y / pxPerPt / 1000.0
        if (!inOverscroll && vx * vx + vy * vy < IosScrollBounce.minFlingSpeedSqPtPerMs) {
            return 0.0 to 0.0
        }
        return vx to vy
    }

    private fun launchDetachedSettle() {
        if (!modifierNode.isAttached || !hasOverscroll()) return
        settleJob?.cancel()
        settleJob = modifierNode.coroutineScope.launch {
            runBounce(0.0, 0.0, null, 0.0, System.nanoTime(), isDetached = true)
            detachedBounce = false
        }
    }

    private fun fallbackPerformFling(): (suspend (Velocity) -> Velocity)? {
        val state = scrollState ?: return null
        val fling = BlazeFlingBehavior(density, this, decelerationRate)
        return { vel ->
            val axisV = if (orientation == Orientation.Vertical) vel.y else vel.x
            if (axisV == 0f) {
                Velocity.Zero
            } else {
                var remainingScrollV = 0f
                state.scroll {
                    remainingScrollV = with(fling) { performFling(scrollDelta(axisV)) }
                }
                val consumedFingerV = axisV - scrollDelta(remainingScrollV)
                if (orientation == Orientation.Vertical) Velocity(0f, consumedFingerV) else Velocity(consumedFingerV, 0f)
            }
        }
    }

    private suspend fun runBounce(
        initialVx: Double,
        initialVy: Double,
        performFling: (suspend (Velocity) -> Velocity)?,
        initialRestMs: Double,
        startNanos: Long,
        isDetached: Boolean = false,
    ) {
        wakeZone()
        if (revealable() > 0.0 && shownX.floatValue == 0f && initialVx == 0.0) {
            val y = shownY.floatValue.toDouble()
            if (y > 0.0 || (y == 0.0 && initialVy > 0.0)) {
                runTopZone(initialVy, performFling ?: fallbackPerformFling(), isDetached)
                return
            }
        }
        val myGen = touchGeneration
        bounceCount++
        try {
            val tick = IosScrollBounce.stepMs
            var x = shownX.floatValue.toDouble()
            var y = shownY.floatValue.toDouble()
            var vx = initialVx
            var vy = initialVy
            var (nx, nvx) = if (x != 0.0 || vx != 0.0) IosScrollBounce.bounceStep(x, vx, tick, decelerationRate) else (0.0 to 0.0)
            var (ny, nvy) = if (y != 0.0 || vy != 0.0) IosScrollBounce.bounceStep(y, vy, tick, decelerationRate) else (0.0 to 0.0)
            var phase = initialRestMs.coerceIn(0.0, tick)
            var last = startNanos

            if (phase > 0.0) {
                setShown(x + (nx - x) * phase / tick, y + (ny - y) * phase / tick)
            }

            val flingHandler = performFling ?: fallbackPerformFling()

            loop@ while (true) {
                val now = withInfiniteAnimationFrameNanos { it }
                if (!isDetached && (fingerDown || detachedBounce || myGen != touchGeneration)) break@loop
                phase += ((now - last) / 1e6).coerceIn(0.0, 4.0 * tick)
                last = now
                while (phase >= tick) {
                    phase -= tick
                    val beforeX = x
                    val beforeY = y
                    x = nx; vx = nvx
                    y = ny; vy = nvy

                    val crossedX = beforeX != 0.0 && (
                        (x != 0.0 && sign(x) != sign(beforeX)) ||
                            (abs(x) < IosScrollBounce.restPt && sign(vx) == -sign(beforeX) && abs(vx) >= IosScrollBounce.stopVelocityPtPerMs)
                        )
                    val crossedY = beforeY != 0.0 && (
                        (y != 0.0 && sign(y) != sign(beforeY)) ||
                            (abs(y) < IosScrollBounce.restPt && sign(vy) == -sign(beforeY) && abs(vy) >= IosScrollBounce.stopVelocityPtPerMs)
                        )

                    if ((crossedX || crossedY) && flingHandler != null && !detachedBounce) {
                        val overshootX = if (crossedX && sign(x) != sign(beforeX)) x else 0.0
                        val overshootY = if (crossedY && sign(y) != sign(beforeY)) y else 0.0
                        if (crossedX) x = 0.0
                        if (crossedY) y = 0.0
                        setShown(x, y)
                        val state = scrollState
                        if (state != null) {
                            val overshootPt = if (orientation == Orientation.Vertical) overshootY else overshootX
                            if (abs(overshootPt) > 1e-4) {
                                state.dispatchRawDelta(scrollDelta((overshootPt * pxPerPt).toFloat()))
                            }
                        }
                        val inward = toComposeVelocity(if (crossedX) vx else 0.0, if (crossedY) vy else 0.0)
                        val left = inward - flingHandler(inward)
                        if (crossedX) vx = left.x / pxPerPt / 1000.0
                        if (crossedY) vy = left.y / pxPerPt / 1000.0
                        if (vx != 0.0 && (!axisAllowsBounce(isVertical = false) || !canOverscroll(Offset(vx.toFloat(), 0f)))) vx = 0.0
                        if (vy != 0.0 && (!axisAllowsBounce(isVertical = true) || !canOverscroll(Offset(0f, vy.toFloat())))) vy = 0.0
                        if (x == 0.0 && y == 0.0 && vx == 0.0 && vy == 0.0) break@loop
                        val (rest, hitNanos) = bridge.consumeEdgeRest(System.nanoTime())
                        IosScrollBounce.bounceStep(x, vx, tick, decelerationRate).let { nx = it.first; nvx = it.second }
                        IosScrollBounce.bounceStep(y, vy, tick, decelerationRate).let { ny = it.first; nvy = it.second }
                        phase = rest.coerceIn(0.0, tick)
                        last = if (rest > 0.0) hitNanos else System.nanoTime()
                        continue
                    }

                    val bouncingX = abs(x) >= IosScrollBounce.restPt
                    val bouncingY = abs(y) >= IosScrollBounce.restPt
                    if (!bouncingX && !bouncingY && (vx * vx + vy * vy < IosScrollBounce.stopSpeedSqPtPerMs || flingHandler == null)) {
                        x = 0.0; vx = 0.0; nx = 0.0; nvx = 0.0
                        y = 0.0; vy = 0.0; ny = 0.0; nvy = 0.0
                        setShown(0.0, 0.0)
                        IosScrollBounce.trace?.invoke("bounce x=0.00,0.00 v=0.0000,0.0000")
                        break@loop
                    }

                    if (!bouncingX && abs(vx) < IosScrollBounce.stopVelocityPtPerMs) {
                        x = 0.0; vx = 0.0; nx = 0.0; nvx = 0.0
                    } else {
                        IosScrollBounce.bounceStep(x, vx, tick, decelerationRate).let { nx = it.first; nvx = it.second }
                    }

                    if (!bouncingY && abs(vy) < IosScrollBounce.stopVelocityPtPerMs) {
                        y = 0.0; vy = 0.0; ny = 0.0; nvy = 0.0
                    } else {
                        IosScrollBounce.bounceStep(y, vy, tick, decelerationRate).let { ny = it.first; nvy = it.second }
                    }

                    IosScrollBounce.trace?.invoke("bounce x=%.2f,%.2f v=%.4f,%.4f".format(x, y, vx, vy))
                }
                setShown(x + (nx - x) * phase / tick, y + (ny - y) * phase / tick)
            }
        } catch (c: CancellationException) {
            throw c
        } finally {
            bounceCount = (bounceCount - 1).coerceAtLeast(0)
            if (!hasOverscroll()) detachedBounce = false
        }
    }

    private suspend fun runTopZone(
        initialVy: Double,
        flingHandler: (suspend (Velocity) -> Velocity)?,
        isDetached: Boolean,
    ) {
        val myGen = touchGeneration
        bounceCount++
        zoneActive.value = true
        try {
            val tick = IosScrollBounce.stepMs
            val r = revealable()
            val lnU = ln(decelerationRate)
            var y = shownY.floatValue.toDouble()
            var v = initialVy
            val collapsible = (detents?.collapsible?.invoke() ?: 0f).toDouble()
            val projected = maxOf(-y - v * decelerationRate / (1.0 - decelerationRate), -r)
            val target = if (y > r) -r else retargetToDetent(projected, scrollDetentOffsets(r, collapsible, canScroll = true))
            var mode: Int
            var edge: Double
            when {
                y > r -> { mode = 0; edge = r }
                target <= -r -> if (projected > -r) { mode = 0; edge = r } else { mode = 1; edge = r }
                target == 0.0 -> { mode = 0; edge = 0.0 }
                else -> { mode = 2; edge = 0.0 }
            }
            IosScrollBounce.trace?.invoke("zone y=%.2f v=%.4f target=%.2f mode=%d".format(y, v, target, mode))
            fun next(y0: Double, v0: Double): Pair<Double, Double> = if (mode == 0) {
                val (x, nv) = IosScrollBounce.bounceStep(y0 - edge, v0, tick, decelerationRate)
                (edge + x) to nv
            } else {
                (y0 + IosScrollBounce.decelerationDistance(v0, tick, decelerationRate)) to v0 * IosScrollBounce.e(lnU * tick)
            }
            var (ny, nv) = next(y, v)
            var phase = 0.0
            var last = withInfiniteAnimationFrameNanos { it }
            loop@ while (true) {
                val now = withInfiniteAnimationFrameNanos { it }
                if (!isDetached && (fingerDown || detachedBounce || myGen != touchGeneration)) return
                phase += ((now - last) / 1e6).coerceIn(0.0, 4.0 * tick)
                last = now
                while (phase >= tick) {
                    phase -= tick
                    y = ny; v = nv
                    if (mode == 1 && y >= r) { mode = 0; edge = r }
                    if (mode == 1 && abs(v) < IosScrollBounce.stopVelocityPtPerMs) {
                        mode = 0; edge = if (retargetToDetent(-y, doubleArrayOf(-r, 0.0)) <= -r) r else 0.0
                    }
                    val intoContent = y <= 0.0 && (mode == 2 || (mode == 0 && edge == 0.0 && v <= -IosScrollBounce.stopVelocityPtPerMs))
                    if (intoContent) {
                        setShown(0.0, 0.0)
                        zoneActive.value = false
                        detents?.open = false
                        if (flingHandler != null && v < 0.0) flingHandler(toComposeVelocity(0.0, v))
                        return
                    }
                    if (mode == 2 && abs(v) < IosScrollBounce.stopVelocityPtPerMs) {
                        mode = 0; edge = if (retargetToDetent(-y, doubleArrayOf(-r, 0.0)) <= -r) r else 0.0
                    }
                    if (mode == 0 && abs(y - edge) < IosScrollBounce.restPt && v * v < IosScrollBounce.stopSpeedSqPtPerMs) {
                        setShown(0.0, edge)
                        detents?.open = edge > 0.0
                        zoneActive.value = false
                        IosScrollBounce.trace?.invoke("zone rest=%.2f".format(edge))
                        return
                    }
                    next(y, v).let { ny = it.first; nv = it.second }
                    IosScrollBounce.trace?.invoke("zone y=%.2f v=%.4f mode=%d".format(y, v, mode))
                }
                setShown(0.0, y + (ny - y) * phase / tick)
            }
        } catch (c: CancellationException) {
            throw c
        } finally {
            bounceCount = (bounceCount - 1).coerceAtLeast(0)
        }
    }

    internal fun contentDetentTarget(projectedPt: Double): Double? {
        val d = detents ?: return null
        if (orientation != Orientation.Vertical || yNow() != 0.0) return null
        val s0 = contentOffsetPt?.invoke() ?: return null
        val r = revealable()
        val state = scrollState
        val canScroll = r > 0.0 || state == null || state.canScrollForward || state.canScrollBackward
        val offsets = scrollDetentOffsets(r, d.collapsible().toDouble(), canScroll)
        if (offsets.size < 2) return null
        val target = maxOf(s0 + projectedPt, -r)
        val snapped = retargetToDetent(target, offsets)
        return if (snapped == target || snapped < 0.0) null else snapped - s0
    }

    private fun applyDirectDragPt(rawDx: Double, rawDy: Double) {
        wakeZone()
        var dx = rawDx
        var dy = rawDy

        val blockedX = dx != 0.0 && (!axisAllowsBounce(isVertical = false) || !canOverscroll(Offset(dx.toFloat(), 0f)))
        val blockedY = dy != 0.0 && (!axisAllowsBounce(isVertical = true) || !canOverscroll(Offset(0f, dy.toFloat())))
        val detachX = blockedX && (detachedBounce || shownX.floatValue == 0f || sign(dx) == sign(shownX.floatValue.toDouble()))
        val detachY = blockedY && (detachedBounce || shownY.floatValue == 0f || sign(dy) == sign(shownY.floatValue.toDouble()))
        if (detachX || detachY) return

        if (pullX == 0.0 && shownX.floatValue != 0f) pullX = IosScrollBounce.pullFor(shownX.floatValue.toDouble(), widthPt)
        if (pullY == 0.0 && shownY.floatValue != 0f) pullY = revealablePull(shownY.floatValue.toDouble(), revealable(), heightPt)

        if (pullX != 0.0 && dx != 0.0 && sign(dx) != sign(pullX)) {
            val back = if (abs(dx) > abs(pullX)) -pullX else dx
            pullX += back; dx -= back
        }
        if (pullY != 0.0 && dy != 0.0 && sign(dy) != sign(pullY)) {
            val back = if (abs(dy) > abs(pullY)) -pullY else dy
            pullY += back; dy -= back
        }

        val state = scrollState
        if (state != null) {
            if (orientation == Orientation.Vertical && pullY == 0.0 && dy != 0.0) {
                val consumedScrollPx = state.dispatchRawDelta((-dy * pxPerPt).toFloat())
                dy += consumedScrollPx / pxPerPt.toDouble()
            } else if (orientation == Orientation.Horizontal && pullX == 0.0 && dx != 0.0) {
                val consumedScrollPx = state.dispatchRawDelta(scrollDelta((dx * pxPerPt).toFloat()))
                dx -= scrollDelta(consumedScrollPx) / pxPerPt.toDouble()
            }
        }

        if (abs(dx) > 1e-6 && (pullX != 0.0 || (axisAllowsBounce(isVertical = false) && canOverscroll(Offset(dx.toFloat(), 0f))))) {
            pullX += dx
        }
        if (abs(dy) > 1e-6 && (pullY != 0.0 || (axisAllowsBounce(isVertical = true) && canOverscroll(Offset(0f, dy.toFloat()))))) {
            pullY += dy
        }

        setShown(
            IosScrollBounce.rubberBand(pullX, widthPt),
            revealableShown(pullY, revealable(), heightPt),
        )
        updateZoneAfterDrag()
    }

    private fun toComposeVelocity(vxPtPerMs: Double, vyPtPerMs: Double): Velocity =
        Velocity((vxPtPerMs * 1000.0 * pxPerPt).toFloat(), (vyPtPerMs * 1000.0 * pxPerPt).toFloat())

    private fun toWindowPt(localPos: Offset): Offset {
        val c = coordinates
        val win = if (c != null && c.isAttached) c.localToWindow(localPos) else localPos
        return Offset(win.x / pxPerPt, win.y / pxPerPt)
    }

    private fun centroid(pointers: Map<PointerId, Offset>): Offset {
        if (pointers.isEmpty()) return Offset.Zero
        var sx = 0f; var sy = 0f
        for (p in pointers.values) { sx += p.x; sy += p.y }
        val n = pointers.size.toFloat()
        return Offset(sx / n, sy / n)
    }

    private val modifierNode = object : Modifier.Node(), LayoutModifierNode, LayoutAwareModifierNode, PointerInputModifierNode,
        IosScrollContainerNode {
        override fun onPlaced(coordinates: LayoutCoordinates) {
            this@BlazeOverscrollEffect.coordinates = coordinates
        }

        override fun onRemeasured(size: IntSize) {
            widthPt = size.width / pxPerPt.toDouble()
            heightPt = size.height / pxPerPt.toDouble()
        }

        override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
            val placeable = measurable.measure(constraints)
            return layout(placeable.width, placeable.height) {
                if (restingOpen) placeable.place(0, kotlin.math.round(revealable() * pxPerPt).toInt())
                else if (!shownActive.value) placeable.place(0, 0)
                else placeable.placeWithLayer(0, 0) {
                    translationX = shownX.floatValue * pxPerPt
                    translationY = shownY.floatValue * pxPerPt
                }
            }
        }

        override val canScrollX: Boolean get() = orientation == Orientation.Horizontal
        override val canScrollY: Boolean get() = orientation == Orientation.Vertical
        override val isMoving: Boolean get() = bridge.isFlinging || bouncing || hasOverscroll()
        override val isPanning: Boolean get() = fingerDown && panBegan

        override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
            if (pass == PointerEventPass.Final) {
                val canDirectCatch = hasOverscroll() || (scrollState != null && caughtAndMoved)
                if (caughtInFlight && !composeDragStartedInGesture && canDirectCatch && !detachedBounce && pendingCatchDelta != Offset.Zero) {
                    val cd = pendingCatchDelta
                    pendingCatchDelta = Offset.Zero
                    val allowX = if (scrollState != null) {
                        orientation == Orientation.Horizontal || shownX.floatValue != 0f || pullX != 0.0
                    } else {
                        shownX.floatValue != 0f || pullX != 0.0
                    }
                    val allowY = if (scrollState != null) {
                        orientation == Orientation.Vertical || shownY.floatValue != 0f || pullY != 0.0
                    } else {
                        shownY.floatValue != 0f || pullY != 0.0
                    }
                    val dx = if (allowX) cd.x.toDouble() else 0.0
                    val dy = if (allowY) cd.y.toDouble() else 0.0
                    if (dx != 0.0 || dy != 0.0) {
                        applyDirectDragPt(dx, dy)
                    }
                    return
                }

                if (contentFits()) {
                    val fd = pendingFitDelta
                    pendingFitDelta = Offset.Zero
                    pendingCentroidDelta = Offset.Zero
                    val scrolling = scrollState?.isScrollInProgress == true
                    if (fingerDown && panBegan && scrolling && !caughtInFlight && !detachedBounce && fd != Offset.Zero) {
                        if (orientation == Orientation.Vertical) applyDirectDragPt(0.0, fd.y.toDouble())
                        else applyDirectDragPt(fd.x.toDouble(), 0.0)
                    }
                    return
                }

                if (multiTouchEvent && !panBegan) {
                    checkPanBegin(vertical = if (scrollState != null) orientation == Orientation.Vertical else
                        abs(lastCentroidPt.y - panStartPt.y) >= abs(lastCentroidPt.x - panStartPt.x))
                    if (!panBegan) { pendingCentroidDelta = Offset.Zero; return }
                    pendingCentroidDelta = Offset.Zero
                }
                if (multiTouchEvent && pointerEvent.changes.none { it.isConsumed } && !detachedBounce && pendingCentroidDelta != Offset.Zero) {
                    if (hasOverscroll() || scrollState != null) {
                        val cd = pendingCentroidDelta
                        pendingCentroidDelta = Offset.Zero
                        val dx = if (shownX.floatValue != 0f || pullX != 0.0 || (scrollState != null && orientation == Orientation.Horizontal)) cd.x.toDouble() else 0.0
                        val dy = if (shownY.floatValue != 0f || pullY != 0.0 || (scrollState != null && orientation == Orientation.Vertical)) cd.y.toDouble() else 0.0
                        if (dx != 0.0 || dy != 0.0) {
                            applyDirectDragPt(dx, dy)
                        }
                    }
                }
                return
            }
            if (pass != PointerEventPass.Initial) return

            val changes = pointerEvent.changes
            val prevCount = activePointers.size
            var listChanged = false
            var anyMoved = false
            var maxTimeMs = 0.0

            for (c in changes) {
                val t = c.uptimeMillis.toDouble()
                if (t > maxTimeMs) maxTimeMs = t
                if (c.changedToDownIgnoreConsumed()) {
                    activePointers[c.id] = toWindowPt(c.position)
                    listChanged = true
                } else if (c.pressed) {
                    val p = toWindowPt(c.position)
                    val prev = activePointers[c.id]
                    if (prev == null) listChanged = true
                    else if (prev != p) anyMoved = true
                    activePointers[c.id] = p
                } else if (activePointers.containsKey(c.id)) {
                    if (activePointers.size == 1 && c.changedToUpIgnoreConsumed()) {
                        val p = toWindowPt(c.position)
                        if (p != activePointers[c.id]) {
                            velocityTracker.addPosition(p.x.toDouble(), p.y.toDouble(), t)
                        }
                    }
                    activePointers.remove(c.id)
                    listChanged = true
                }
            }

            multiTouchEvent = activePointers.size > 1

            when {
                prevCount == 0 && activePointers.isNotEmpty() -> {
                    val nowNanos = System.nanoTime()
                    val wasBouncing = hasOverscroll() || bouncing
                    val wasFlinging = bridge.isFlinging
                    scrubbing = false
                    refreshDrag?.pointerDown()
                    fingerDown = true
                    touchGeneration++
                    caughtInFlight = wasBouncing || wasFlinging
                    caughtAndMoved = false
                    catchTotalMovePt = 0.0
                    composeDragStartedInGesture = false
                    panBegan = caughtInFlight
                    releasedWithoutPan = false
                    dropNextDelta = false
                    pendingFitDelta = Offset.Zero
                    pendingCatchDelta = Offset.Zero
                    preventChildTapInGesture = wasBouncing || bridge.shouldPreventChildTap(nowNanos)
                    if (!detachedBounce) settleJob?.cancel()
                    velocityTracker.reset()
                    dragStartOffsetPt = contentOffsetPt?.invoke() ?: 0.0
                    pendingCentroidDelta = Offset.Zero
                    bridge.fastScroll.onDragStart(maxTimeMs)
                    val c = centroid(activePointers)
                    lastCentroidPt = c
                    panStartPt = c
                    velocityTracker.addPosition(c.x.toDouble(), c.y.toDouble(), maxTimeMs)
                }
                prevCount > 0 && activePointers.isNotEmpty() && listChanged -> {
                    pendingCentroidDelta = Offset.Zero
                    pendingCatchDelta = Offset.Zero
                    val c = centroid(activePointers)
                    pendingFitDelta = Offset.Zero
                    if (panStartPt.isSpecified && lastCentroidPt.isSpecified) panStartPt += c - lastCentroidPt
                    lastCentroidPt = c
                    velocityTracker.rebase(c.x.toDouble(), c.y.toDouble(), maxTimeMs)
                }
                activePointers.isNotEmpty() -> {
                    val c = centroid(activePointers)
                    val step = if (lastCentroidPt != Offset.Unspecified) c - lastCentroidPt else Offset.Zero
                    if (step != Offset.Zero) {
                        catchTotalMovePt += hypot(step.x.toDouble(), step.y.toDouble())
                        if (catchTotalMovePt >= 1.0) caughtAndMoved = true
                    }
                    if (caughtInFlight && !composeDragStartedInGesture && !detachedBounce && (hasOverscroll() || scrollState != null)) {
                        pendingCatchDelta += step
                    }
                    if (multiTouchEvent) pendingCentroidDelta += step else pendingCentroidDelta = Offset.Zero
                    lastCentroidPt = c
                    if (panBegan) pendingFitDelta += step
                    checkPanBeginOnMove()
                    if (anyMoved || step != Offset.Zero) {
                        velocityTracker.addPosition(c.x.toDouble(), c.y.toDouble(), maxTimeMs)
                        bridge.lastPanUpdateMs = maxTimeMs
                    }
                }
                prevCount > 0 && activePointers.isEmpty() -> {
                    if (preventChildTapInGesture && !caughtAndMoved) {
                        for (c in changes) {
                            if (c.changedToUpIgnoreConsumed()) c.consume()
                        }
                    }
                    lastUpTimeMs = maxTimeMs
                    endPointer()
                }
            }
        }

        override fun onCancelPointerInput() {
            activePointers.clear()
            lastCentroidPt = Offset.Unspecified
            pendingCentroidDelta = Offset.Zero
            pendingCatchDelta = Offset.Zero
            multiTouchEvent = false
            endPointer()
        }

        private fun endPointer() {
            if (!fingerDown && activePointers.isEmpty()) return
            val wasTapCatch = caughtInFlight && !caughtAndMoved
            activePointers.clear()
            lastCentroidPt = Offset.Unspecified
            pendingCentroidDelta = Offset.Zero
            pendingFitDelta = Offset.Zero
            pendingCatchDelta = Offset.Zero
            multiTouchEvent = false
            fingerDown = false
            releasedWithoutPan = !panBegan
            panStartPt = Offset.Unspecified
            preventChildTapInGesture = false
            if (hasOverscroll() && !bouncing && !detachedBounce && !scrubbing && isAttached) {
                settleJob?.cancel()
                settleJob = coroutineScope.launch {
                    withInfiniteAnimationFrameNanos { }
                    if (!fingerDown && !bouncing && !detachedBounce && hasOverscroll()) {
                        val (vx, vy) = if (wasTapCatch) {
                            0.0 to 0.0
                        } else {
                            velocityTracker.releaseVelocity(inOverscroll = true, upTimeMs = lastUpTimeMs)
                        }
                        val bx = if (shownX.floatValue != 0f) vx else 0.0
                        val by = if (shownY.floatValue != 0f) vy else 0.0
                        pullX = 0.0; pullY = 0.0
                        runBounce(bx, by, fallbackPerformFling(), 0.0, System.nanoTime())
                    }
                }
            }
        }
    }

    override val node: DelegatableNode get() = modifierNode
}

/**
 * Remember a [BlazeOverscrollEffect] bound to the current [LocalDensity] with an always-fresh [canOverscroll] callback.
 * A [ScrollState] given as [scrollState] also tells an enclosing [BlazeTabView] or [BlazeNavigationStack] the exact scroll
 * position, so they follow scrolling done in code too.
 */
@Composable
fun rememberBlazeOverscrollEffect(
    scrollState: ScrollableState? = null,
    orientation: Orientation = Orientation.Vertical,
    bounces: Boolean = true,
    alwaysBounceVertical: Boolean = true,
    alwaysBounceHorizontal: Boolean = true,
    decelerationRate: BlazeScrollDecelerationRate = BlazeScrollDecelerationRate.Normal,
    canOverscroll: (Offset) -> Boolean = { true },
): BlazeOverscrollEffect = rememberBlazeOverscrollEffect(scrollState, orientation, bounces, alwaysBounceVertical,
    alwaysBounceHorizontal, decelerationRate, reportScroll = true, canOverscroll)

@Composable
internal fun rememberBlazeOverscrollEffect(
    scrollState: ScrollableState?,
    orientation: Orientation = Orientation.Vertical,
    bounces: Boolean = true,
    alwaysBounceVertical: Boolean = true,
    alwaysBounceHorizontal: Boolean = true,
    decelerationRate: BlazeScrollDecelerationRate = BlazeScrollDecelerationRate.Normal,
    reportScroll: Boolean,
    canOverscroll: (Offset) -> Boolean = { true },
): BlazeOverscrollEffect {
    val density = LocalDensity.current
    val currentCanOverscroll by rememberUpdatedState(canOverscroll)
    val observer = LocalGlassScrollObserver.current.takeIf { reportScroll }
    val detents = LocalScrollDetents.current.takeIf { reportScroll && orientation == Orientation.Vertical }
    val effect = remember(density, scrollState, orientation, bounces, alwaysBounceVertical, alwaysBounceHorizontal, decelerationRate) {
        BlazeOverscrollEffect(
            density = density,
            canOverscroll = { currentCanOverscroll(it) },
            scrollState = scrollState,
            orientation = orientation,
            bounces = bounces,
            alwaysBounceVertical = alwaysBounceVertical,
            alwaysBounceHorizontal = alwaysBounceHorizontal,
            decelerationRate = decelerationRate.factor,
        )
    }
    val source = remember(scrollState, effect) {
        when (scrollState) {
            is androidx.compose.foundation.ScrollState -> ScrollStateSource(scrollState, effect)
            is androidx.compose.foundation.lazy.LazyListState -> LazyListScrollSource(scrollState, effect)
            is androidx.compose.foundation.lazy.grid.LazyGridState -> LazyGridScrollSource(scrollState, effect)
            else -> null
        }
    }
    effect.lazySource = source as? LazyScrollSource
    effect.rightToLeft = orientation == Orientation.Horizontal &&
        LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    effect.contentOffsetPt = source?.let { src -> { src.offsetPx / density.density.toDouble() } }
    if (orientation == Orientation.Vertical) {
        effect.detents = detents
        if (source != null) androidx.compose.runtime.DisposableEffect(observer, source) {
            val detach = observer?.attach(source)
            onDispose { detach?.invoke() }
        }
    }
    return effect
}

/** Remember a [BlazeFlingBehavior] bound to the current [LocalDensity] and optionally paired with [overscrollEffect]. */
@Composable
fun rememberBlazeFlingBehavior(
    overscrollEffect: BlazeOverscrollEffect? = null,
    decelerationRate: BlazeScrollDecelerationRate = BlazeScrollDecelerationRate.Normal,
): BlazeFlingBehavior {
    val density = LocalDensity.current
    return remember(density, overscrollEffect, decelerationRate) {
        BlazeFlingBehavior(density, overscrollEffect, decelerationRate.factor)
    }
}

/**
 * Vertically scrollable modifier with full UIKit scroll physics: rubber-band overscroll, bounce, deceleration,
 * edge split-frame, multi-touch centroid tracking, repeated-flick acceleration and zero-deadzone in-flight catch.
 * Drop-in replacement for Compose's `Modifier.verticalScroll(state)`.
 *
 * As SwiftUI's `ScrollView`, it fills the page and keeps its content clear of the bars by itself: in a
 * [BlazeNavigationStack] the content starts below the navigation bar (and ends above a bottom toolbar), in a
 * [BlazeTabView] it ends above the tab bar. [contentPadding] overrides that room.
 */
fun Modifier.blazeVerticalScroll(
    state: ScrollState,
    enabled: Boolean = true,
    bounces: Boolean = true,
    alwaysBounce: Boolean = true,
    decelerationRate: BlazeScrollDecelerationRate = BlazeScrollDecelerationRate.Normal,
    contentPadding: androidx.compose.foundation.layout.PaddingValues? = null,
): Modifier = composed {
    var targetBehavior by remember { mutableStateOf<BlazeScrollTargetBehavior?>(null) }
    var layoutEnabled by remember { mutableStateOf(true) }
    this.glassVerticalScrollImpl(state, enabled, bounces, alwaysBounce, decelerationRate, contentPadding,
        if (layoutEnabled) targetBehavior else null)
        .modifierLocalConsumer { targetBehavior = ModifierLocalScrollTargetBehavior.current }
        .modifierLocalConsumer { layoutEnabled = ModifierLocalScrollTargetLayoutEnabled.current }
        .shieldFromScrollHost()
}

internal fun Modifier.glassVerticalScrollImpl(
    state: ScrollState,
    enabled: Boolean = true,
    bounces: Boolean = true,
    alwaysBounce: Boolean = true,
    decelerationRate: BlazeScrollDecelerationRate = BlazeScrollDecelerationRate.Normal,
    contentPadding: androidx.compose.foundation.layout.PaddingValues? = null,
    targetBehavior: BlazeScrollTargetBehavior? = null,
): Modifier = composed {
    val effectiveRate = if (targetBehavior != null) BlazeScrollDecelerationRate.Fast else decelerationRate
    val overscroll = rememberBlazeOverscrollEffect(
        scrollState = state,
        orientation = Orientation.Vertical,
        bounces = bounces,
        alwaysBounceVertical = alwaysBounce,
        decelerationRate = effectiveRate,
    )
    val fling = rememberBlazeFlingBehavior(overscroll, effectiveRate)
    overscroll.scrollTargetProvider = targetBehavior?.let {
        scrollTargetProviderForScrollState(it, state, LocalDensity.current.density)
    }
    val bars = LocalGlassContentPadding.current
    val tabBar = LocalTabBarBottomClearance.current
    val padding = contentPadding ?: remember(bars, tabBar) {
        if (bars == null && tabBar <= 0f) null else BarsPadding(bars, tabBar)
    }
    var marginRules by remember { mutableStateOf(emptyList<ContentMarginsRule>()) }
    val margins = resolveContentMargins(marginRules, forIndicators = false)
    val totalPadding: androidx.compose.foundation.layout.PaddingValues? = when {
        margins.isZero -> padding
        padding == null -> androidx.compose.foundation.layout.PaddingValues(
            start = margins.leading, top = margins.top, end = margins.trailing, bottom = margins.bottom)
        else -> object : androidx.compose.foundation.layout.PaddingValues {
            override fun calculateLeftPadding(layoutDirection: androidx.compose.ui.unit.LayoutDirection) =
                padding.calculateLeftPadding(layoutDirection) +
                    (if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) margins.leading else margins.trailing)
            override fun calculateRightPadding(layoutDirection: androidx.compose.ui.unit.LayoutDirection) =
                padding.calculateRightPadding(layoutDirection) +
                    (if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) margins.trailing else margins.leading)
            override fun calculateTopPadding() = padding.calculateTopPadding() + margins.top
            override fun calculateBottomPadding() = padding.calculateBottomPadding() + margins.bottom
        }
    }
    val indicatorSource = remember(state, overscroll) { ScrollStateSource(state, overscroll) }
    glassScrollIndicator(indicatorSource)
        .modifierLocalConsumer { marginRules = ModifierLocalContentMargins.current }
        .verticalScroll(state, enabled = enabled, flingBehavior = fling, overscrollEffect = overscroll)
        .then(if (totalPadding != null) Modifier.padding(totalPadding) else Modifier)
}

@androidx.compose.runtime.Stable
private class BarsPadding(private val bars: androidx.compose.foundation.layout.PaddingValues?, private val tabBarDp: Float) :
    androidx.compose.foundation.layout.PaddingValues {
    override fun calculateTopPadding() = bars?.calculateTopPadding() ?: 0.dp
    override fun calculateBottomPadding() = (bars?.calculateBottomPadding() ?: 0.dp) + tabBarDp.dp
    override fun calculateLeftPadding(layoutDirection: androidx.compose.ui.unit.LayoutDirection) =
        bars?.calculateLeftPadding(layoutDirection) ?: 0.dp
    override fun calculateRightPadding(layoutDirection: androidx.compose.ui.unit.LayoutDirection) =
        bars?.calculateRightPadding(layoutDirection) ?: 0.dp
}

/**
 * Horizontally scrollable modifier with full UIKit scroll physics: rubber-band overscroll, bounce, deceleration,
 * edge split-frame, multi-touch centroid tracking, repeated-flick acceleration and zero-deadzone in-flight catch.
 * Drop-in replacement for Compose's `Modifier.horizontalScroll(state)`.
 */
fun Modifier.blazeHorizontalScroll(
    state: ScrollState,
    enabled: Boolean = true,
    bounces: Boolean = true,
    alwaysBounce: Boolean = true,
    decelerationRate: BlazeScrollDecelerationRate = BlazeScrollDecelerationRate.Normal,
): Modifier = composed {
    var targetBehavior by remember { mutableStateOf<BlazeScrollTargetBehavior?>(null) }
    var layoutEnabled by remember { mutableStateOf(true) }
    this.glassHorizontalScrollImpl(state, enabled, bounces, alwaysBounce, decelerationRate,
        if (layoutEnabled) targetBehavior else null)
        .modifierLocalConsumer { targetBehavior = ModifierLocalScrollTargetBehavior.current }
        .modifierLocalConsumer { layoutEnabled = ModifierLocalScrollTargetLayoutEnabled.current }
        .shieldFromScrollHost()
}

internal fun Modifier.glassHorizontalScrollImpl(
    state: ScrollState,
    enabled: Boolean = true,
    bounces: Boolean = true,
    alwaysBounce: Boolean = true,
    decelerationRate: BlazeScrollDecelerationRate = BlazeScrollDecelerationRate.Normal,
    targetBehavior: BlazeScrollTargetBehavior? = null,
): Modifier = composed {
    val effectiveRate = if (targetBehavior != null) BlazeScrollDecelerationRate.Fast else decelerationRate
    val overscroll = rememberBlazeOverscrollEffect(
        scrollState = state,
        orientation = Orientation.Horizontal,
        bounces = bounces,
        alwaysBounceHorizontal = alwaysBounce,
        decelerationRate = effectiveRate,
    )
    val fling = rememberBlazeFlingBehavior(overscroll, effectiveRate)
    overscroll.scrollTargetProvider = targetBehavior?.let {
        scrollTargetProviderForScrollState(it, state, LocalDensity.current.density)
    }
    var marginRules by remember { mutableStateOf(emptyList<ContentMarginsRule>()) }
    val margins = resolveContentMargins(marginRules, forIndicators = false)
    this
        .modifierLocalConsumer { marginRules = ModifierLocalContentMargins.current }
        .horizontalScroll(state, enabled = enabled, flingBehavior = fling, overscrollEffect = overscroll)
        .then(if (!margins.isZero) Modifier.padding(
            start = margins.leading, top = margins.top, end = margins.trailing, bottom = margins.bottom)
            else Modifier)
}

internal class IosOverscrollFactory(private val density: Density) : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = BlazeOverscrollEffect(density)
    override fun equals(other: Any?) = other is IosOverscrollFactory && other.density == density
    override fun hashCode() = density.hashCode()
}
