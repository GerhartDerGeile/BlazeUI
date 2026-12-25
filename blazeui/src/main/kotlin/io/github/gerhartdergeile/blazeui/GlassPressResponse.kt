package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.withFrameNanos
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

internal data class GlassPressProfile(
    val liftScalePoints: Double,
    val springs: GlassSpringSettings,
    val scaleDistanceThreshold: Double = DISTANCE_LARGE,
    val bigGlowOpacity: Double = BIG_GLOW_LARGE,
    val littleGlowOpacity: Double = LITTLE_GLOW_LARGE,
    val littleGlowDissipationDistance: Double = LITTLE_GLOW_DISSIPATION,
) {
    companion object {
        const val ULTRA_SMALL_LIMIT = 120.0
        private const val SMALL = 44.0
        private const val LARGE = 160.0
        private const val LIFT_SMALL = 16.0
        private const val LIFT_LARGE = 4.0
        private const val DISTANCE_SMALL = 6000.0
        private const val DISTANCE_LARGE = 24000.0
        private const val DISTANCE_ULTRA_SMALL = 2000.0
        private const val BIG_GLOW_SMALL = 1.0
        private const val BIG_GLOW_LARGE = 0.0
        private const val LITTLE_GLOW_SMALL = 0.3
        private const val LITTLE_GLOW_LARGE = 0.2
        private const val LITTLE_GLOW_ULTRA_SMALL = 1.0
        private const val LITTLE_GLOW_DISSIPATION = 50.0

        val smallSprings = springs(0.375, 0.4, 0.625, 0.262)
        val largeSprings = springs(0.6, 0.36, 0.625, 0.314)

        private fun springs(damping: Double, response: Double, trackingDamping: Double, trackingResponse: Double) =
            GlassSpringSettings(behaviorType = 2, dampingRatio = damping, response = response,
                trackingDampingRatio = trackingDamping, trackingResponse = trackingResponse,
                retargetImpulse = 0.0, trackingRetargetImpulse = 0.0, smoothingAndProjectionEnabled = false,
                dampingRatioSmoothing = 0.0, responseSmoothing = 0.0, trackingDampingRatioSmoothing = 0.0,
                trackingResponseSmoothing = 0.0, inertialTargetSmoothingRatio = 0.0, inertialProjectionDeceleration = 0.0)

        private fun weight(side: Double) = ((side - SMALL) / (LARGE - SMALL)).coerceIn(0.0, 1.0)
        private fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t

        val MENU = GlassPressProfile(0.0, springs(0.5, 0.6, 0.5, 0.6), DISTANCE_SMALL, 0.0, 0.5, LITTLE_GLOW_DISSIPATION)

        fun forSize(width: Double, height: Double): GlassPressProfile {
            require(width > 0 && height > 0)
            val long = max(width, height)
            val short = min(width, height)
            if (long < ULTRA_SMALL_LIMIT) return GlassPressProfile(LIFT_SMALL, smallSprings, DISTANCE_ULTRA_SMALL,
                BIG_GLOW_SMALL, LITTLE_GLOW_ULTRA_SMALL)
            val lift = lerp(LIFT_SMALL, LIFT_LARGE, weight(short))
            val distance = lerp(DISTANCE_SMALL, DISTANCE_LARGE, weight(short))
            val t = weight(long)
            val s = smallSprings; val l = largeSprings
            return GlassPressProfile(lift, s.copy(
                dampingRatio = lerp(s.dampingRatio, l.dampingRatio, t), response = lerp(s.response, l.response, t),
                trackingDampingRatio = lerp(s.trackingDampingRatio, l.trackingDampingRatio, t),
                trackingResponse = lerp(s.trackingResponse, l.trackingResponse, t)), distance,
                lerp(BIG_GLOW_SMALL, BIG_GLOW_LARGE, weight(short)), lerp(LITTLE_GLOW_SMALL, LITTLE_GLOW_LARGE, weight(short)))
        }
    }

    fun targetScale(width: Double, height: Double, pressed: Boolean): Double =
        if (!pressed) 1.0 else max(width, height).let { (it + liftScalePoints) / it }

    fun flexTarget(width: Double, height: Double, lifted: Boolean,
                   translationX: Double = 0.0, translationY: Double = 0.0,
                   internalX: Double = 0.0, internalY: Double = 0.0): GlassFlex {
        if (!lifted) return GlassFlex.IDENTITY
        val base = targetScale(width, height, true)
        val k = scaleDistanceThreshold
        fun stretch(t: Double, c: Double) = abs(c) / (k * 4) + (abs(t) - abs(c)) / k
        val dx = if (translationX != 0.0) stretch(translationX, internalX) else 0.0
        val dy = if (translationY != 0.0) stretch(translationY, internalY) else 0.0
        return GlassFlex(base + dx - dy, base - dx + dy,
            width * dx * sign(translationX), height * dy * sign(translationY))
    }

    fun flexTargetForFinger(width: Double, height: Double, lifted: Boolean,
                            startX: Double, startY: Double, fingerX: Double, fingerY: Double): GlassFlex {
        if (!lifted) return GlassFlex.IDENTITY
        var flex = targetScale(width, height, true).let { GlassFlex(it, it, 0.0, 0.0) }
        repeat(FIXED_POINT_STEPS) {
            val tx = (fingerX - startX) / flex.scaleX
            val ty = (fingerY - startY) / flex.scaleY
            val localX = width / 2 + (fingerX - width / 2 - flex.driftX) / flex.scaleX
            val localY = height / 2 + (fingerY - height / 2 - flex.driftY) / flex.scaleY
            flex = flexTarget(width, height, true, tx, ty,
                localX.coerceIn(0.0, width) - startX, localY.coerceIn(0.0, height) - startY)
        }
        return flex
    }
}

internal fun GlassPressProfile.glowInput(width: Double, height: Double, finger: GlassFinger): Pair<Pair<Double, Double>, Double> {
    val sx = finger.down.x.toDouble(); val sy = finger.down.y.toDouble()
    val fx = finger.now.x.toDouble(); val fy = finger.now.y.toDouble()
    if (fx == sx && fy == sy) return (sx to sy) to 0.0
    val f = flexTargetForFinger(width, height, true, sx, sy, fx, fy)
    val x = width / 2 + (fx - width / 2 - f.driftX) / f.scaleX
    val y = height / 2 + (fy - height / 2 - f.driftY) / f.scaleY
    return (x.coerceIn(0.0, width) to y.coerceIn(0.0, height)) to kotlin.math.hypot(x - sx, y - sy)
}

private const val FIXED_POINT_STEPS = 12

internal data class GlassFlex(val scaleX: Double, val scaleY: Double, val driftX: Double, val driftY: Double) {
    companion object { val IDENTITY = GlassFlex(1.0, 1.0, 0.0, 0.0) }
}

internal class GlassPressSpring(initial: Double = 1.0) {
    var value = initial; private set
    var velocity = 0.0; private set
    var target = initial; private set
    private var dampingRatio = 1.0
    private var response = 0.3
    private var state = GlassAnimationState.NONE

    fun retarget(newTarget: Double, tracking: Boolean, settings: GlassSpringSettings) {
        val next = if (tracking) GlassAnimationState.TRACKING else GlassAnimationState.NON_TRACKING
        val transition = selectGlassSpringTransition(state, next, settings)
        dampingRatio = transition.dampingRatio
        response = transition.response
        state = next
        target = newTarget
    }

    fun snap(v: Double) { value = v; target = v; velocity = 0.0 }

    val atRest: Boolean get() = abs(value - target) < 1e-5 && abs(velocity) < 1e-4

    fun step(dt: Double) {
        if (dt <= 0) return
        val w = 2 * PI / response
        val z = dampingRatio
        val x0 = value - target
        val v0 = velocity
        val x: Double; val v: Double
        when {
            z < 1 -> {
                val wd = w * sqrt(1 - z * z)
                val e = exp(-z * w * dt)
                val b = (v0 + z * w * x0) / wd
                val c = cos(wd * dt); val s = sin(wd * dt)
                x = e * (x0 * c + b * s)
                v = e * ((-z * w) * (x0 * c + b * s) + (-x0 * wd * s + b * wd * c))
            }
            z == 1.0 -> {
                val e = exp(-w * dt)
                val b = v0 + w * x0
                x = (x0 + b * dt) * e
                v = (b - w * (x0 + b * dt)) * e
            }
            else -> {
                val r = w * sqrt(z * z - 1)
                val r1 = -z * w + r; val r2 = -z * w - r
                val c2 = (v0 - r1 * x0) / (r2 - r1); val c1 = x0 - c2
                x = c1 * exp(r1 * dt) + c2 * exp(r2 * dt)
                v = c1 * r1 * exp(r1 * dt) + c2 * r2 * exp(r2 * dt)
            }
        }
        value = target + x
        velocity = v
        if (atRest) { value = target; velocity = 0.0 }
    }
}

@Stable
internal class GlassFlexState internal constructor() {
    internal val springs = List(4) { GlassPressSpring(if (it < 2) 1.0 else 0.0) }
    internal var since = 0.0
    var value by mutableStateOf(GlassFlex.IDENTITY); internal set
}

@Composable
internal fun rememberGlassFlex(profile: GlassPressProfile, target: GlassFlex, tracking: Boolean,
    state: GlassFlexState = remember(profile) { GlassFlexState() }, enabled: Boolean = true): GlassFlexState {
    val wanted = rememberUpdatedState(target to tracking)
    if (!enabled) return state
    LaunchedEffect(state, profile, enabled) {
        fun publish() { val v = state.springs.map { it.value }; state.value = GlassFlex(v[0], v[1], v[2], v[3]) }
        var applied: Pair<GlassFlex, Boolean>? = null
        var last = -1L
        while (true) {
            if (applied == wanted.value && state.springs.all { it.atRest }) {
                publish()
                last = -1L
                snapshotFlow { wanted.value }.first { it != applied }
            }
            val (goal, track) = wanted.value
            if (goal to track != applied) {
                val goals = listOf(goal.scaleX, goal.scaleY, goal.driftX, goal.driftY)
                state.springs.forEachIndexed { i, s -> s.retarget(goals[i], track, profile.springs) }
                if (applied?.second != track) state.since = 0.0
                applied = goal to track
            }
            while (applied == wanted.value && state.springs.any { !it.atRest }) {
                val now = withFrameNanos { it }
                if (last >= 0) {
                    val step = ((now - last) / 1e9).let { if (track) it else GlassPresentationHold.step(state.since, it) }
                    state.since += step
                    state.springs.forEach { it.step(step) }
                }
                last = now
                publish()
            }
        }
    }
    return state
}

@Composable
internal fun rememberGlassPressScale(widthDp: Float, heightDp: Float, pressed: Boolean, interactive: Boolean = true): State<Float> {
    val profile = remember(widthDp, heightDp) { GlassPressProfile.forSize(widthDp.toDouble(), heightDp.toDouble()) }
    val spring = remember(widthDp, heightDp) { GlassPressSpring() }
    val scale = remember(widthDp, heightDp) { mutableFloatStateOf(1f) }
    LaunchedEffect(pressed, interactive, profile) {
        val lifted = pressed && interactive
        spring.retarget(profile.targetScale(widthDp.toDouble(), heightDp.toDouble(), lifted), lifted, profile.springs)
        var last = withFrameNanos { it }
        while (!spring.atRest) {
            val now = withFrameNanos { it }
            spring.step((now - last) / 1e9)
            last = now
            scale.floatValue = spring.value.toFloat()
        }
        scale.floatValue = spring.value.toFloat()
    }
    return scale
}
