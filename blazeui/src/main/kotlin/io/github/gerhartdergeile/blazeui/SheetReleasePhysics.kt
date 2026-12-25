package io.github.gerhartdergeile.blazeui

import kotlin.math.abs

internal enum class SheetReleaseReason { POSITION, PROJECTION, HIGH_SPEED_STEP }

internal data class SheetReleaseDecision(
    val targetIndex: Int,
    val releaseIndex: Int,
    val unconstrainedHeightDp: Float,
    val velocityDpSec: Float,
    val effectiveVelocityDpSec: Float,
    val projectedHeightDp: Float,
    val reason: SheetReleaseReason,
)

internal object SheetReleasePhysics {
    const val minimumProjectionSpeedDpSec = 250f
    const val decelerationRate = 0.99
    const val highSpeedThresholdDpSec = 1000f
    val projectionFactorSeconds = (decelerationRate / (1.0 - decelerationRate) / 1000.0).toFloat()

    fun decide(heightDp: Float, velocityDpSec: Float, detentsDp: List<Float>): SheetReleaseDecision {
        require(heightDp.isFinite() && velocityDpSec.isFinite())
        require(detentsDp.isNotEmpty() && detentsDp.all { it.isFinite() })
        require(detentsDp.zipWithNext().all { (a, b) -> a <= b })
        fun nearest(point: Float) = detentsDp.indices.minBy { abs(detentsDp[it] - point) }
        val releaseIndex = nearest(heightDp)
        val effective = if (abs(velocityDpSec) < minimumProjectionSpeedDpSec) 0f else velocityDpSec
        val projected = heightDp + effective * projectionFactorSeconds
        var target = nearest(projected)
        var reason = if (target == releaseIndex) SheetReleaseReason.POSITION else SheetReleaseReason.PROJECTION
        if (abs(velocityDpSec) >= highSpeedThresholdDpSec && target == releaseIndex) {
            val currentPoint = detentsDp[releaseIndex]
            val step = when {
                velocityDpSec > 0f && heightDp > currentPoint -> 1
                velocityDpSec < 0f && heightDp < currentPoint -> -1
                else -> 0
            }
            val advanced = (target + step).coerceIn(detentsDp.indices)
            if (advanced != target) reason = SheetReleaseReason.HIGH_SPEED_STEP
            target = advanced
        }
        return SheetReleaseDecision(target, releaseIndex, heightDp, velocityDpSec, effective, projected, reason)
    }
}
