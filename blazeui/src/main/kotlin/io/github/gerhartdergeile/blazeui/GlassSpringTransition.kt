package io.github.gerhartdergeile.blazeui

internal enum class GlassAnimationState { NONE, TRACKING, NON_TRACKING }

internal data class GlassSpringSettings(
    val behaviorType: Int,
    val dampingRatio: Double,
    val response: Double,
    val trackingDampingRatio: Double,
    val trackingResponse: Double,
    val retargetImpulse: Double,
    val trackingRetargetImpulse: Double,
    val smoothingAndProjectionEnabled: Boolean,
    val dampingRatioSmoothing: Double,
    val responseSmoothing: Double,
    val trackingDampingRatioSmoothing: Double,
    val trackingResponseSmoothing: Double,
    val inertialTargetSmoothingRatio: Double,
    val inertialProjectionDeceleration: Double,
) {
    init { require(behaviorType in 0..2) }
}

internal data class GlassSpringTransition(
    val dampingRatio: Double,
    val response: Double,
    val impulse: Double,
    val initialDampingRatioSpecified: Boolean = false,
    val initialResponseSpecified: Boolean = false,
    val initialDampingRatio: Double = 0.0,
    val initialResponse: Double = 0.0,
    val dampingRatioSmoothing: Double = 0.0,
    val responseSmoothing: Double = 0.0,
    val targetSmoothing: Double = 0.0,
    val projectionDeceleration: Double = 0.0,
)

internal fun selectGlassSpringTransition(
    from: GlassAnimationState,
    to: GlassAnimationState,
    settings: GlassSpringSettings,
): GlassSpringTransition = with(settings) {
    if (to == GlassAnimationState.TRACKING) {
        val useTracking = behaviorType != 1
        val initial = smoothingAndProjectionEnabled && from == GlassAnimationState.NONE
        GlassSpringTransition(
            dampingRatio = if (useTracking) trackingDampingRatio else dampingRatio,
            response = if (useTracking) trackingResponse else response,
            impulse = if (useTracking) trackingRetargetImpulse else retargetImpulse,
            initialDampingRatioSpecified = initial,
            initialResponseSpecified = initial,
            initialDampingRatio = if (initial) dampingRatio else 0.0,
            initialResponse = if (initial) response else 0.0,
            dampingRatioSmoothing = if (smoothingAndProjectionEnabled) trackingDampingRatioSmoothing else 0.0,
            responseSmoothing = if (smoothingAndProjectionEnabled) trackingResponseSmoothing else 0.0,
        )
    } else {
        val project = smoothingAndProjectionEnabled && from == GlassAnimationState.TRACKING
        GlassSpringTransition(
            dampingRatio = dampingRatio,
            response = response,
            impulse = retargetImpulse,
            dampingRatioSmoothing = if (smoothingAndProjectionEnabled) dampingRatioSmoothing else 0.0,
            responseSmoothing = if (smoothingAndProjectionEnabled) responseSmoothing else 0.0,
            targetSmoothing = if (project) inertialTargetSmoothingRatio * trackingResponse else 0.0,
            projectionDeceleration = if (project) inertialProjectionDeceleration else 0.0,
        )
    }
}
