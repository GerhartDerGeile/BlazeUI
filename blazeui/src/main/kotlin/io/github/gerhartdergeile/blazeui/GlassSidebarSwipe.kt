package io.github.gerhartdergeile.blazeui

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

internal const val SWIPE_EDGE_HYSTERESIS = 12f
internal const val SWIPE_CONTENT_HYSTERESIS = 26.6f

internal const val SWIPE_EDGE_ZONE = 9f

internal fun popRubberBand(p: Float): Float {
    val extent = 0.5f
    val c = 0.55f
    fun band(x: Float) = (1f - 1f / (c * x / extent + 1f)) * extent
    return when {
        p > 1f -> 1f + band(p - 1f)
        p < 0f -> -band(-p)
        else -> p
    }
}

internal const val POP_TRACKING_TIME_CONSTANT = 0.036f

internal const val POP_SPRING_STIFFNESS = 438.649084f
internal const val POP_SPRING_DAMPING_RATIO = 0.85f
internal const val PUSH_SPRING_DAMPING_RATIO = 1f

internal const val POP_PARALLAX = 0.3f
internal const val POP_DIMMING_ALPHA = 0.1f
internal const val POP_SHADOW_OPACITY = 0.04f
internal const val POP_SHADOW_RADIUS = 12f

internal fun popSwipeCompletes(translation: Float, fingerVelocity: Float, width: Float): Boolean =
    (translation + fingerVelocity * POP_PROJECTION_TIME) / width >= POP_THRESHOLD

internal const val POP_THRESHOLD = 0.476f
internal const val POP_PROJECTION_TIME = 0.26f

internal fun sidebarSwipeOpens(fraction: Float, velocityPtSec: Float): Boolean = when {
    velocityPtSec > SIDEBAR_SWIPE_VELOCITY -> true
    velocityPtSec < -SIDEBAR_SWIPE_VELOCITY -> false
    else -> fraction >= 0.5f
}
internal const val SIDEBAR_SWIPE_VELOCITY = 300f

internal fun sidebarDimmingAlpha(dark: Boolean) = if (dark) 0.48f else 0.2f

internal fun uikitCriticalSpringStiffness(normalizedVelocity: Float, durationSec: Float = 0.5f, epsilon: Float = 0.001f): Float {
    require(durationSec > 0f && epsilon in 0f..1f)
    val v0 = max(0f, normalizedVelocity).toDouble(); val t = durationSec.toDouble()
    fun f(w: Double) = exp(-w * t) * (1.0 + (w - v0) * t) - epsilon
    var lo = max(0.0, v0) + 1.0 / t; var hi = lo
    while (f(hi) > 0.0) hi *= 2.0
    repeat(80) { val mid = (lo + hi) / 2.0; if (f(mid) > 0.0) lo = mid else hi = mid }
    val w = (lo + hi) / 2.0
    return (w * w).toFloat()
}

internal fun sidebarReleaseVelocity(velocityPtSec: Float, extent: Float, remaining: Float): Float {
    val d = extent * remaining
    return if (d > 0f) abs(velocityPtSec) / d else 0f
}

internal fun popTrackingStep(current: Float, target: Float, dtSec: Float): Float =
    target + (current - target) * exp(-max(0f, dtSec) / POP_TRACKING_TIME_CONSTANT)

internal fun springResponse(stiffness: Float) = (2.0 * Math.PI / sqrt(stiffness.toDouble())).toFloat()
