package io.github.gerhartdergeile.blazeui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign

internal object IosSheetSpring {
    const val responseSec = 0.3441442326f
    const val dampingRatioNormal = 1f
    const val dampingRatioHighSpeed = 0.8f
    val stiffness: Float get() = (2.0*PI/responseSec).pow(2).toFloat()
    const val rubberBandCoefficient = 0.55f
    fun rubberBand(x: Float, dimension: Float): Float {
        if(dimension<=0f) return 0f
        return (1f-1f/(abs(x)*rubberBandCoefficient/dimension+1f))*dimension*sign(x)
    }
}
