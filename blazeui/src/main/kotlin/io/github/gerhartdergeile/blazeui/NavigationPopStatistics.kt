package io.github.gerhartdergeile.blazeui

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal class NavigationPopStatistics {
    var samples = 0
        private set
    private var lastCall = 0.0
    private var previousTime = 0.0
    private var previousPercent = 0.0
    var previousVelocity = 0.0
        private set
    private var previousAcceleration = 0.0
    var averageVelocity = 0.0
        private set
    var averageAcceleration = 0.0
        private set
    private val velocities = DoubleArray(3)
    private val accelerations = DoubleArray(3)
    var inEdgeFlickPhase = false
        private set

    fun reset() { samples = 0; inEdgeFlickPhase = false }

    fun first(timeSeconds: Double, percent: Double, velocity: Double) {
        lastCall = timeSeconds
        previousTime = timeSeconds
        previousPercent = max(0.0, percent)
        previousVelocity = velocity
        previousAcceleration = 0.0
        averageVelocity = velocity
        averageAcceleration = 0.0
        velocities.fill(0.0); accelerations.fill(0.0)
        velocities[0] = velocity
        samples = 1
        inEdgeFlickPhase = true
    }

    fun update(timeSeconds: Double, rawPercent: Double, velocity: Double) {
        if (samples == 0) { first(timeSeconds, rawPercent, velocity); return }
        val percent = max(0.0, rawPercent)
        val sinceLastCall = timeSeconds - lastCall
        lastCall = timeSeconds
        if (sinceLastCall < MIN_INTERVAL) {
            if (sinceLastCall <= MIN_INTERVAL_MOVED) return
            if (previousPercent == percent) return
        }
        val dt = timeSeconds - previousTime
        val n = samples
        val i = n % 3
        averageVelocity = if (n <= 2) (averageVelocity * n + velocity) / (n + 1) else (averageVelocity * 3 - velocities[i] + velocity) / 3
        velocities[i] = velocity
        if (inEdgeFlickPhase && abs(averageVelocity) < EDGE_FLICK_BOOST_THRESHOLD) inEdgeFlickPhase = false
        var acceleration = (velocity - previousVelocity) / dt
        val change = acceleration - previousAcceleration
        if (abs(change) > MAX_ACCELERATION_STEP) acceleration = previousAcceleration + if (change > 0) MAX_ACCELERATION_STEP else -MAX_ACCELERATION_STEP
        averageAcceleration = if (n <= 2) (averageAcceleration * n + acceleration) / (n + 1) else (averageAcceleration * 3 - accelerations[i] + acceleration) / 3
        accelerations[i] = acceleration
        previousAcceleration = acceleration
        previousVelocity = velocity
        previousPercent = percent
        previousTime = timeSeconds
        samples = n + 1
    }

    fun decide(percent: Double, widthDp: Double, liftVelocity: Double, moved: Boolean): Pair<Boolean, Double> {
        val pop: Boolean
        var velocity: Double
        if (samples >= 3 && moved) {
            val t = NavigationTransition.DURATION.toDouble()
            val predicted = percent + averageVelocity * t + 0.5 * averageAcceleration * t * t
            pop = predicted > min(NavigationTransition.POP_DISTANCE / widthDp, 0.5)
            velocity = previousVelocity
        } else {
            pop = averageVelocity > 0.0 && moved
            velocity = liftVelocity
        }
        if (inEdgeFlickPhase) velocity *= EDGE_FLICK_VELOCITY_BOOST
        return pop to velocity
    }

    companion object {
        const val MIN_INTERVAL = 0.01
        const val MIN_INTERVAL_MOVED = 0.001
        const val MAX_ACCELERATION_STEP = 5.0
        const val EDGE_FLICK_BOOST_THRESHOLD = 1.5
        const val EDGE_FLICK_VELOCITY_BOOST = 4.25
    }
}
