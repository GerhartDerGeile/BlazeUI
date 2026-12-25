package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.staticCompositionLocalOf

internal class GlassInspector(
    val material: ((shortSideDp: Float, ios: Pair<GlassProfile, GlassOptics>) -> Pair<GlassProfile, GlassOptics>)? = null,
    val diagnostic: Int = 0,
    val onFlex: ((GlassFlex) -> Unit)? = null,
    val onGlow: ((GlassGlow) -> Unit)? = null,
)

internal val LocalGlassInspector = staticCompositionLocalOf<GlassInspector?> { null }

internal fun GlassInspector?.material(shortSideDp: Float, ios: Pair<GlassProfile, GlassOptics>): Pair<GlassProfile, GlassOptics> =
    this?.material?.invoke(shortSideDp, ios) ?: ios
