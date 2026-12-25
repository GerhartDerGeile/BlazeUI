package io.github.gerhartdergeile.blazeui

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

internal class GlassSpringTrack(start: Double) {
    private var target = start
    private var zeta = 1.0
    private var omega = 0.0
    private var t0 = 0.0
    private var x0 = 0.0
    private var v0 = 0.0

    fun snap(value: Double) { target = value; omega = 0.0; x0 = 0.0; v0 = 0.0 }

    fun animate(now: Double, to: Double, damping: Double, response: Double, startVelocity: Double? = null) {
        val x = value(now); val v = startVelocity ?: velocity(now)
        target = to; zeta = damping.coerceIn(0.01, 1.0); omega = 2.0 * PI / response
        t0 = now; x0 = x - to; v0 = v
    }

    fun value(now: Double): Double = target + offset(now).first
    fun velocity(now: Double): Double = offset(now).second

    fun settled(now: Double, eps: Double = 5e-4): Boolean {
        if (omega == 0.0) return true
        val (x, v) = offset(now)
        return kotlin.math.abs(x) < eps && kotlin.math.abs(v) / omega < eps
    }

    private fun offset(now: Double): Pair<Double, Double> {
        if (omega == 0.0) return 0.0 to 0.0
        val t = (now - t0).coerceAtLeast(0.0)
        if (zeta >= 1.0) {
            val b = v0 + omega * x0
            val e = exp(-omega * t)
            return (x0 + b * t) * e to (b - omega * (x0 + b * t)) * e
        }
        val wd = omega * sqrt(1 - zeta * zeta)
        val b = (v0 + zeta * omega * x0) / wd
        val e = exp(-zeta * omega * t); val c = cos(wd * t); val s = sin(wd * t)
        return (x0 * c + b * s) * e to ((b * wd - zeta * omega * x0) * c - (x0 * wd + zeta * omega * b) * s) * e
    }
}
