package io.github.gerhartdergeile.blazeui

import kotlin.math.hypot
import kotlin.math.tanh

internal class GlassSheetFlex {
    var value: GlassFlex = GlassFlex.IDENTITY; private set
    private val springs = List(4) { GlassPressSpring(if (it < 2) 1.0 else 0.0) }
    private val integrator = VelocityIntegrator()
    private var active = false
    private var down = false
    private var lastNs = Long.MIN_VALUE
    private var lastSample = Double.NEGATIVE_INFINITY

    val velocityY: Double get() = integrator.vy
    val accelerationY: Double get() = integrator.ay

    val settled: Boolean get() = !down && springs.all { it.atRest } && value == GlassFlex.IDENTITY

    fun touchDown(attached: Boolean) {
        down = true
        active = !attached
        if (!active) snapToIdentity()
    }

    fun touchUp() { down = false }

    private fun sample(nanos: Long, centerX: Double, centerY: Double) {
        if (!active || !down) return
        val t = nanos / 1e9
        if (t - lastSample >= SAMPLE_INTERVAL - 0.001) { integrator.add(t, centerX, centerY); lastSample = t }
    }

    fun step(nanos: Long, width: Double, height: Double, centerX: Double, centerY: Double,
             travelX: Double, travelY: Double, insideX: Double, insideY: Double, attached: Boolean): GlassFlex {
        if (!active || attached) { active = false; snapToIdentity(); lastNs = maxOf(lastNs, nanos); return value }
        val move = if (down) { sample(nanos, centerX, centerY); movement(width, height) }
            else { integrator.reset(); lastSample = Double.NEGATIVE_INFINITY; GlassFlex.IDENTITY }
        val profile = GlassPressProfile.forSize(width, height)
        val lifted = profile.flexTarget(width, height, down, travelX, travelY, insideX, insideY)
        val goals = doubleArrayOf(lifted.scaleX + move.scaleX - 1, lifted.scaleY + move.scaleY - 1,
            lifted.driftX + move.driftX, lifted.driftY + move.driftY)
        springs.forEachIndexed { i, s -> if (s.target != goals[i]) s.retarget(goals[i], down, profile.springs) }
        if (lastNs != Long.MIN_VALUE && nanos > lastNs) { val dt = (nanos - lastNs) / 1e9; springs.forEach { it.step(dt) } }
        lastNs = maxOf(lastNs, nanos)
        value = GlassFlex(springs[0].value, springs[1].value, springs[2].value, springs[3].value)
        return value
    }

    private fun movement(w: Double, h: Double): GlassFlex {
        val loW = maxOf(MOVEMENT_MIN, 1 - MOVEMENT_PTS / w); val hiW = minOf(1 + MOVEMENT_PTS / w, MOVEMENT_MAX)
        val loH = maxOf(MOVEMENT_MIN, 1 - MOVEMENT_PTS / h); val hiH = minOf(1 + MOVEMENT_PTS / h, MOVEMENT_MAX)
        val ax = integrator.ax / MOVEMENT_NORM; val ay = integrator.ay / MOVEMENT_NORM
        var sx = 1.0; var sy = 1.0; var dx = 0.0; var dy = 0.0
        if (ax != 0.0) {
            val s = softClamp(lerp(1.0, hiW, ax), loW, hiW)
            sx += s - 1; dx = (1 - s) * 0.5 * w * (if (integrator.vx < 0) -1.0 else 1.0)
            sy += softClamp(lerp(1.0, loH, ax), loH, hiH) - 1
        }
        if (ay != 0.0) {
            val s = softClamp(lerp(1.0, hiH, ay), loH, hiH)
            sy += s - 1; dy = (1 - s) * 0.5 * h * (if (integrator.vy < 0) -1.0 else 1.0)
            sx += softClamp(lerp(1.0, loW, ay), loW, hiW) - 1
        }
        return GlassFlex(sx, sy, dx, dy)
    }

    private fun snapToIdentity() {
        integrator.reset(); lastSample = Double.NEGATIVE_INFINITY
        springs.forEachIndexed { i, s -> s.snap(if (i < 2) 1.0 else 0.0) }
        value = GlassFlex.IDENTITY
    }

    private fun lerp(a: Double, b: Double, t: Double) = (1 - t) * a + t * b

    private fun softClamp(x: Double, lo: Double, hi: Double): Double {
        val r = (hi - lo) / 3.0
        return when {
            x < lo -> lo + r * tanh(0.55 * (x - lo) / r)
            x > hi -> hi + r * tanh(0.55 * (x - hi) / r)
            else -> x
        }
    }

    private companion object {
        const val SAMPLE_INTERVAL = 1.0 / 120.0
        const val MOVEMENT_NORM = 10000.0
        const val MOVEMENT_MIN = 0.9
        const val MOVEMENT_MAX = 1.1
        const val MOVEMENT_PTS = 5.0
    }
}

internal class GlassSheetGlow {
    private val controller = GlassGlowController()
    var value: GlassGlow = GlassGlow.NONE; private set
    private var active = false
    private var down = false
    private var initialX = 0.0
    private var initialY = 0.0
    private var lastNs = Long.MIN_VALUE

    val settled: Boolean get() = !down && controller.settled && !value.visible

    fun touchDown(localX: Double, localY: Double, width: Double, height: Double, attached: Boolean): GlassGlow {
        down = true
        active = !attached
        if (!active) {
            value = controller.snapToNone()
            return value
        }
        initialX = localX
        initialY = localY
        value = controller.touchDown(localX.coerceIn(0.0, width), localY.coerceIn(0.0, height))
        return value
    }

    fun touchMove(localX: Double, localY: Double, width: Double, height: Double, attached: Boolean): GlassGlow {
        if (!active || !down) return value
        if (attached) {
            active = false
            value = controller.snapToNone()
            return value
        }
        val profile = GlassPressProfile.forSize(width, height)
        val dist = hypot(localX - initialX, localY - initialY)
        controller.move(localX.coerceIn(0.0, width), localY.coerceIn(0.0, height),
            dist > profile.littleGlowDissipationDistance)
        return value
    }

    fun touchUp() {
        down = false
        if (active) controller.touchUp()
    }

    fun step(nanos: Long, attached: Boolean): GlassGlow {
        val dt = if (lastNs == Long.MIN_VALUE || nanos <= lastNs) 0.0 else ((nanos - lastNs) / 1e9).coerceAtMost(0.05)
        lastNs = maxOf(lastNs, nanos)
        if (attached) {
            active = false
            if (value != GlassGlow.NONE || !controller.settled) value = controller.snapToNone()
            return value
        }
        if (controller.settled) {
            if (!value.visible) value = GlassGlow.NONE
            return value
        }
        value = controller.step(dt)
        return value
    }
}
