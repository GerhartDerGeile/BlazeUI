package io.github.gerhartdergeile.blazeui

internal data class GlassOptics(
    val innerAmount: Float = -15f,
    val innerHeight: Float = 14f,
    val outerAmount: Float = 16f,
    val outerHeight: Float = 6f,
    val m00: Float = 1f, val m01: Float = 0f,
    val m10: Float = 0f, val m11: Float = 1f,
    val highlightAngle: Float = 135f,
    val highlightHeight: Float = 1.5f,
    val highlightSpread: Float = 0.2125f,
    val highlightAmount: Float = 1f,
    val highlightOffset: Float = 0f,
    val highlightBias: Float = -0.3f,
    val dispersionAmount: Float = 0f,
    val dispersionHeight: Float = 14f,
    val dispersionOffset: Float = 0f,
    val dispersionAngle: Float = 0f,
) {
    init {
        require(listOf(innerAmount, outerAmount, highlightOffset, dispersionOffset).all { it.isFinite() && it in -384f..384f })
        require(listOf(innerHeight, outerHeight, dispersionHeight).all { it.isFinite() && it in 0.25f..384f })
        require(listOf(m00,m01,m10,m11).all { it.isFinite() && it in -4f..4f })
        require(listOf(highlightAngle,dispersionAngle).all { it.isFinite() && it in -360f..360f })
        require(highlightHeight.isFinite() && highlightHeight in 0f..64f)
        require(highlightSpread.isFinite() && highlightSpread in -0.99f..0.99f)
        require(highlightAmount.isFinite() && highlightAmount in 0f..8f)
        require(highlightBias.isFinite() && highlightBias in -1f..1f)
        require(dispersionAmount.isFinite() && dispersionAmount in 0f..8f)
    }

    val supportDp: Float get() = maxOf(maxOf(innerHeight, outerHeight),
        if(highlightHeight > 0f && highlightBias != 0f) maxOf(0f,highlightOffset+highlightHeight) else 0f,
        if(dispersionAmount > 0f) maxOf(0f,dispersionOffset+dispersionHeight) else 0f)

    fun values(): Map<String,String> = linkedMapOf(
        "innerAmount" to innerAmount.toString(), "innerHeight" to innerHeight.toString(),
        "outerAmount" to outerAmount.toString(), "outerHeight" to outerHeight.toString(),
        "m00" to m00.toString(), "m01" to m01.toString(), "m10" to m10.toString(), "m11" to m11.toString(),
        "highlightAngle" to highlightAngle.toString(), "highlightHeight" to highlightHeight.toString(),
        "highlightSpread" to highlightSpread.toString(), "highlightAmount" to highlightAmount.toString(),
        "highlightOffset" to highlightOffset.toString(), "highlightBias" to highlightBias.toString(),
        "dispersionAmount" to dispersionAmount.toString(), "dispersionHeight" to dispersionHeight.toString(),
        "dispersionOffset" to dispersionOffset.toString(), "dispersionAngle" to dispersionAngle.toString(),
    )

    companion object {
        val keys: Set<String> = GlassOptics().values().keys
        fun fromValues(values: Map<String,String>): GlassOptics {
            val defaults = GlassOptics().values()
            fun f(key: String) = (values[key] ?: defaults.getValue(key)).toFloat()
            return GlassOptics(f("innerAmount"),f("innerHeight"),f("outerAmount"),f("outerHeight"),
                f("m00"),f("m01"),f("m10"),f("m11"),f("highlightAngle"),f("highlightHeight"),
                f("highlightSpread"),f("highlightAmount"),f("highlightOffset"),f("highlightBias"),
                f("dispersionAmount"),f("dispersionHeight"),f("dispersionOffset"),f("dispersionAngle"))
        }
    }
}
