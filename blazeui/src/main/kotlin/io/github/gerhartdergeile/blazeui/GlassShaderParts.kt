package io.github.gerhartdergeile.blazeui

internal data class GlassShaderParts(
    val diagnostic: Boolean,
    val union: Boolean,
    val more: Boolean,
    val soft: Boolean,
    val arrow: Boolean,
    val field: Boolean,
    val tint: Boolean,
    val dispersion: Boolean,
    val dropShadow: Boolean,
    val ringShadow: Boolean,
    val keyFill: Boolean,
    val bleed: Boolean,
    val highlight: Boolean,
    val lowSharp: Boolean,
    val lowSpread: Boolean,
    val sharpMix: Boolean,
    val wideMix: Boolean,
    val refractionMix: Boolean,
    val ovalization: Boolean,
    val postFilter: Boolean,
    val levels: Boolean,
    val shade: Boolean = false,
    val reflection: Boolean = false,
) {
    fun constants(): String = listOf(
        "P_DIAG" to diagnostic, "P_UNION" to union, "P_MORE" to more, "P_SOFT" to soft, "P_ARROW" to arrow,
        "P_FIELD" to field, "P_TINT" to tint, "P_DISPERSION" to dispersion, "P_DROP" to dropShadow,
        "P_RING" to ringShadow, "P_KEYFILL" to keyFill, "P_BLEED" to bleed, "P_HIGHLIGHT" to highlight,
        "P_LOWSHARP" to lowSharp, "P_LOWSPREAD" to lowSpread, "P_SHARPMIX" to sharpMix, "P_WIDEMIX" to wideMix,
        "P_REFMIX" to refractionMix, "P_OVAL" to ovalization, "P_POST" to postFilter, "P_LEVELS" to levels, "P_SHADE" to shade,
        "P_REFLECT" to reflection,
    ).joinToString("") { (name, on) -> "const bool $name = $on;\n" }

    companion object {
        fun of(diagnostic: Int, optics: GlassOptics, profile: GlassProfile, tint: GlassTint?,
            union: GlassShapeUnion? = null, more: Boolean = false, arrow: Boolean = false, field: Boolean = false, shade: Boolean = false,
            reflection: Boolean = false) =
            GlassShaderParts(
                diagnostic = diagnostic != 0,
                union = union != null,
                more = more,
                soft = union != null && union.softnessDp > 1f,
                arrow = arrow,
                field = field,
                tint = tint != null,
                dispersion = optics.dispersionAmount != 0f,
                dropShadow = profile.shadowOpacity > 0f,
                ringShadow = profile.ringShadowOpacity > 0f,
                keyFill = profile.rimLight > 0f,
                bleed = profile.bleedOpacity > 0f,
                highlight = optics.highlightHeight > 0f,
                lowSharp = profile.lowLevelSharp,
                lowSpread = profile.interiorSpreadTexels > 0f,
                sharpMix = profile.sharpMix > 0f,
                wideMix = profile.wideLevel > profile.atlasLevels[1],
                refractionMix = profile.refractionOpacity > 0f,
                ovalization = profile.gradientOvalization > 0f,
                postFilter = profile.postFilter,
                levels = diagnostic != 0 || !profile.readsLowLevelOnly,
                shade = shade,
                reflection = reflection,
            )
    }
}
