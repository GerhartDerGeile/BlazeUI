package io.github.gerhartdergeile.blazeui

import kotlin.math.cos

internal enum class GlassMaterialKind {
    SHEET,
    REGULAR,
    BUTTON,
    CLEAR;

    companion object {
        fun parse(value: String): GlassMaterialKind = valueOf(value.uppercase())
        fun defaultFor(sheet: Boolean): GlassMaterialKind = if (sheet) SHEET else REGULAR
    }
}

internal data class GlassProfile(
    val kind: GlassMaterialKind,
    val refractionThreshold0: Float,
    val refractionThreshold1: Float,
    val refractionOpacity: Float,
    val blurRadius: Float,
    val blurDistances: List<Float>,
    val blurOpacities: List<Float>,
    val fillBlurRadius: Float,
    val fillLightenOpacity: Float,
    val faceBlack: Float,
    val faceWhite: Float,
    val faceSaturation: Float,
    val faceFill: List<Float>,
    val faceMaxLuma: Float,
    val clampLimit: Float,
    val postFilter: Boolean,
    val atlasSigmasDp: List<Float>,
    val atlasLevels: List<Float>,
    val lowLevelSharp: Boolean,
    val interiorSpreadTexels: Float = 0f,
    val ringShadowOpacity: Float = 0f,
    val ringShadowRadius: Float = 0f,
    val ringShadowStroke: Float = 0f,
    val ringShadowMask: Float = 0f,
    val ringShadowOffsetY: Float = 0f,
    val shadowOpacity: Float = 0f,
    val shadowRadius: Float = 0f,
    val shadowFaceOpacity: Float = 0f,
    val shadowOffsetY: Float = 0f,
    val shadowColor: List<Float> = listOf(0f, 0f, 0f),
    val rimLight: Float = 0f,
    val rimKeySpread: Float = KEY_SPREAD_GLASS_EFFECT,
    val rimKeyPart: Float = 1f,
    val rimMatrix: List<Float> = KeyFillHighlight.MATRIX.toList(),
    val fillDarkenOpacity: Float = 0f,
    val bleedOpacity: Float = 0f,
    val bleedAmount: Float = 0f,
    val bleedHeight: Float = 1f,
    val bleedSpreadDp: Float = 0f,
    val bleedDistance0: Float = 1f,
    val bleedDistance1: Float = 0f,
    val bleedDarkenBlend: Boolean = true,
    val bleedBlack: Float = 0f,
    val bleedWhite: Float = 1f,
    val bleedSaturation: Float = 1f,
    val gradientOvalization: Float = 0f,
    val faceOpacity: Float = 1f,
    val fillNormalOpacity: Float = 0f,
    val sharpMix: Float = 0f,
    val wideLevel: Float = 0f,
) {
    init {
        require(blurDistances.size == 4 && blurOpacities.size == 4 && faceFill.size == 4)
        require(atlasSigmasDp.size == 3 && atlasLevels.size == 2 && atlasLevels[1] > atlasLevels[0])
        require((blurDistances + blurOpacities + faceFill + atlasSigmasDp + atlasLevels).all { it.isFinite() })
        require(refractionThreshold0 != refractionThreshold1)
        require(rimMatrix.size == 12 && rimMatrix.all { it.isFinite() })
    }

    fun blurRadiusAt(d: Float): Float {
        var opacity = blurOpacities[0]
        for (i in 0..2) {
            val span = blurDistances[i + 1] - blurDistances[i]
            val w = if (span == 0f) (if (d >= blurDistances[i]) 1f else 0f)
                else ((d - blurDistances[i]) / span).coerceIn(0f, 1f)
            opacity += (blurOpacities[i + 1] - blurOpacities[i]) * w
        }
        return blurRadius * opacity
    }

    fun outerWeightAt(d: Float): Float = refractionOpacity *
        ((d - refractionThreshold0) / (refractionThreshold1 - refractionThreshold0)).coerceIn(0f, 1f)

    fun withPresence(p: Float, depth: Float = p, captureScale: Float = SHEET_CAPTURE_SCALE): GlassProfile {
        if (p >= 1f && depth >= 1f) return this
        val q = p.coerceIn(0f, 1f); val r = depth.coerceIn(0f, 1f)
        fun from(none: Float, value: Float, x: Float = q) = none + (value - none) * x
        val opacities = blurOpacities.mapIndexed { i, o -> o * (if (i < 2) r else q) }
        val radius = blurRadius * q; val fillRadius = fillBlurRadius * q
        val middle = maxOf(radius * opacities[0], 0.02f); val edge = minOf(maxOf(radius * opacities[1], 0.01f), middle * 0.5f)
        val fillSigma = mipSigmaDp(fillRadius, captureScale); val middleSigma = mipSigmaDp(middle, captureScale)
        val bleedSigma = mipSigmaDp(fillBlurRadius, captureScale) * bleedHeight * r / fillBlurRadius
        return copy(blurRadius = radius, blurOpacities = opacities, fillBlurRadius = fillRadius,
            blurDistances = blurDistances.map { it * q },
            refractionOpacity = refractionOpacity * q, refractionThreshold0 = minOf(refractionThreshold0 * q, -0.01f),
            atlasLevels = listOf(edge, middle),
            atlasSigmasDp = listOf(mipSigmaDp(edge, captureScale), middleSigma, fillSigma).map { it / 0.57735026f },
            sharpMix = 1f - (middleSigma / TILE_SIGMA).coerceIn(0f, 1f).let { it * it },
            fillLightenOpacity = fillLightenOpacity * q, fillDarkenOpacity = fillDarkenOpacity * q,
            fillNormalOpacity = fillNormalOpacity * q,
            faceBlack = faceBlack * q, faceWhite = from(1f, faceWhite), faceSaturation = from(1f, faceSaturation),
            faceFill = faceFill.take(3) + faceFill[3] * q, faceMaxLuma = from(1f, faceMaxLuma), faceOpacity = q,
            ringShadowOpacity = ringShadowOpacity * q, ringShadowRadius = from(1f, ringShadowRadius),
            ringShadowStroke = ringShadowStroke * q, ringShadowOffsetY = ringShadowOffsetY * q,
            shadowOpacity = shadowOpacity * q, shadowRadius = shadowRadius * q,
            bleedOpacity = bleedOpacity * r, bleedAmount = bleedAmount * r, bleedHeight = maxOf(bleedHeight * r, 0.25f),
            bleedBlack = bleedBlack * q, bleedWhite = from(1f, bleedWhite), bleedSaturation = from(1f, bleedSaturation),
            bleedSpreadDp = kotlin.math.sqrt(maxOf(bleedSigma * bleedSigma - fillSigma * fillSigma, 0f)),
            rimLight = rimLight * q)
    }

    internal fun meltingFrom(from: GlassProfile, p: Float, depth: Float = p): GlassProfile {
        val q = p.coerceIn(0f, 1f); val r = depth.coerceIn(0f, 1f)
        if (q >= 1f && r >= 1f) return this
        if (q <= 0f && r <= 0f) return from
        fun mix(a: Float, b: Float, x: Float) = a + (b - a) * x
        fun mix(a: List<Float>, b: List<Float>, x: Float) = a.zip(b) { m, n -> mix(m, n, x) }
        return copy(refractionOpacity = mix(from.refractionOpacity, refractionOpacity, q),
            blurRadius = mix(from.blurRadius, blurRadius, q), blurDistances = mix(from.blurDistances, blurDistances, q),
            blurOpacities = mix(from.blurOpacities, blurOpacities, r),
            fillBlurRadius = mix(from.fillBlurRadius, fillBlurRadius, q), fillLightenOpacity = mix(from.fillLightenOpacity, fillLightenOpacity, q),
            fillDarkenOpacity = mix(from.fillDarkenOpacity, fillDarkenOpacity, q), fillNormalOpacity = mix(from.fillNormalOpacity, fillNormalOpacity, q),
            faceBlack = mix(from.faceBlack, faceBlack, q), faceWhite = mix(from.faceWhite, faceWhite, q),
            faceSaturation = mix(from.faceSaturation, faceSaturation, q), faceFill = mix(from.faceFill, faceFill, q),
            faceMaxLuma = mix(from.faceMaxLuma, faceMaxLuma, r), faceOpacity = mix(from.faceOpacity, faceOpacity, q),
            atlasSigmasDp = mix(from.atlasSigmasDp, atlasSigmasDp, r), atlasLevels = mix(from.atlasLevels, atlasLevels, r),
            interiorSpreadTexels = mix(from.interiorSpreadTexels, interiorSpreadTexels, r),
            sharpMix = mix(from.sharpMix, sharpMix, r), wideLevel = mix(from.wideLevel, wideLevel, r),
            ringShadowOpacity = mix(from.ringShadowOpacity, ringShadowOpacity, q), ringShadowRadius = mix(from.ringShadowRadius, ringShadowRadius, q),
            ringShadowStroke = mix(from.ringShadowStroke, ringShadowStroke, q), ringShadowMask = mix(from.ringShadowMask, ringShadowMask, q),
            ringShadowOffsetY = mix(from.ringShadowOffsetY, ringShadowOffsetY, q),
            shadowOpacity = mix(from.shadowOpacity, shadowOpacity, r), shadowRadius = mix(from.shadowRadius, shadowRadius, r),
            shadowFaceOpacity = mix(from.shadowFaceOpacity, shadowFaceOpacity, r), shadowOffsetY = mix(from.shadowOffsetY, shadowOffsetY, r),
            rimLight = mix(from.rimLight, rimLight, q), rimKeySpread = mix(from.rimKeySpread, rimKeySpread, q), rimMatrix = mix(from.rimMatrix, rimMatrix, q),
            bleedOpacity = mix(from.bleedOpacity, bleedOpacity, r), bleedAmount = mix(from.bleedAmount, bleedAmount, q),
            bleedHeight = mix(from.bleedHeight, bleedHeight, q), bleedSpreadDp = mix(from.bleedSpreadDp, bleedSpreadDp, q),
            gradientOvalization = mix(from.gradientOvalization, gradientOvalization, q))
    }

    fun scaled(s: Float, tiles: Boolean = true): GlassProfile = if (s == 1f) this else {
        val k = maxOf(s, 0.005f)
        copy(refractionThreshold0 = refractionThreshold0 * k, refractionThreshold1 = refractionThreshold1 * k,
            blurDistances = blurDistances.map { it * k },
            atlasSigmasDp = if (tiles) atlasSigmasDp.map { it * k } else atlasSigmasDp,
            sharpMix = if (tiles) 1f - (atlasSigmasDp[1] * 0.57735026f * k / TILE_SIGMA).coerceIn(0f, 1f).let { it * it } else sharpMix,
            ringShadowRadius = ringShadowRadius * k, ringShadowStroke = ringShadowStroke * k, ringShadowOffsetY = ringShadowOffsetY * k,
            shadowRadius = shadowRadius * k, shadowOffsetY = shadowOffsetY * k,
            bleedAmount = bleedAmount * k, bleedHeight = maxOf(bleedHeight * k, 0.01f), bleedSpreadDp = bleedSpreadDp * k,
            bleedDistance0 = bleedDistance0 * k, bleedDistance1 = bleedDistance1 * k)
    }

    val interiorSupportDp: Float get() {
        var support = 0f
        for (i in 0..2) if (blurOpacities[i + 1] != blurOpacities[i])
            support = maxOf(support, -blurDistances[i], -blurDistances[i + 1])
        if (refractionOpacity != 0f) support = maxOf(support, -refractionThreshold0, -refractionThreshold1)
        return support
    }

    val effectSupportDp: Float get() = maxOf(
        if (ringShadowOpacity > 0f) ringShadowOffsetY + ringShadowStroke + 3f * ringShadowRadius else 0f,
        if (bleedOpacity > 0f) bleedHeight else 0f, 0f)

    val faceMatrix: LumaChromaMatrix get() =
        computeLumaChromaMatrix(faceBlack, faceWhite, faceSaturation, faceFill[0], faceFill[1], faceFill[2], faceFill[3])

    val bleedMatrix: LumaChromaMatrix get() =
        computeLumaChromaMatrix(bleedBlack, bleedWhite, bleedSaturation, 0f, 0f, 0f, 0f)

    fun values(): Map<String, String> = linkedMapOf(
        "material" to kind.name.lowercase(),
        "refractionThreshold" to "$refractionThreshold0,$refractionThreshold1",
        "refractionOpacity" to refractionOpacity.toString(), "blurRadius" to blurRadius.toString(),
        "blurDistances" to blurDistances.joinToString(","), "blurOpacities" to blurOpacities.joinToString(","),
        "fillBlurRadius" to fillBlurRadius.toString(), "fillLightenOpacity" to fillLightenOpacity.toString(),
        "fillDarkenOpacity" to fillDarkenOpacity.toString(),
        "face" to "$faceBlack,$faceWhite,$faceSaturation", "faceFill" to faceFill.joinToString(","),
        "faceMaxLuma" to faceMaxLuma.toString(), "clampLimit" to clampLimit.toString(), "postFilter" to postFilter.toString(),
        "ringShadow" to "$ringShadowOpacity,$ringShadowRadius,$ringShadowStroke,$ringShadowMask,$ringShadowOffsetY",
        "shadow" to "$shadowOpacity,$shadowRadius,$shadowFaceOpacity,$shadowOffsetY,${shadowColor.joinToString(",")}", "rimLight" to rimLight.toString(),
        "rimKeySpread" to rimKeySpread.toString(),
        "bleed" to "$bleedOpacity,$bleedAmount,$bleedHeight,$bleedSpreadDp,$bleedDistance0,$bleedDistance1," +
            "$bleedDarkenBlend,$bleedBlack,$bleedWhite,$bleedSaturation",
        "gradientOvalization" to gradientOvalization.toString(), "faceOpacity" to faceOpacity.toString(),
    )

    internal val readsLowLevelOnly: Boolean
        get() = blurRadius == 0f && atlasLevels[0] == 0f && bleedOpacity == 0f &&
            fillLightenOpacity == 0f && fillDarkenOpacity == 0f && fillNormalOpacity == 0f

    companion object {
        object KeyFillHighlight {
            const val KEY_ANGLE = 0f
            const val HEIGHT = 1f
            val SPREAD_COS = cos(1.3962634f)
            const val AMOUNT = 1f / 0.5f - 2f
            const val CURVATURE = 0.75f
            const val DIFFUSE_HEIGHT = 8f * HEIGHT
            val DIFFUSE_SPREAD_COS = cos(0.65f * 1.3962634f)
            const val DIFFUSE_AMOUNT = 1f / (0.5f * 0.15f) - 2f
            val MATRIX = floatArrayOf(
                1.1201999f, -0.1894f, -0.019f, 0.1471f,
                -0.0563f, 0.98709995f, -0.0191f, 0.1471f,
                -0.0563f, -0.1893f, 1.1574f, 0.1471f)
            const val GAIN = 1.645f
        }

        private val INTERIOR_TENT_TEXELS = 1f / kotlin.math.sqrt(6f)

        private fun bleedSpreadDp(bleedRadius: Float, fillRadius: Float): Float {
            val fill = iosMipSigmaDp(fillRadius)
            val target = fill * bleedRadius / fillRadius
            return kotlin.math.sqrt(maxOf(target * target - fill * fill, 0f))
        }

        private fun iosMipSigmaDp(radius: Float): Float = when (radius) {
            8f -> 13.3f
            5f -> 8.5f
            else -> error("no mip fit for radius $radius")
        }

        val mapsSheet = GlassProfile(
            kind = GlassMaterialKind.SHEET,
            refractionThreshold0 = -6f, refractionThreshold1 = 0f, refractionOpacity = 0.6f,
            blurRadius = 15f,
            blurDistances = listOf(0f, -7f, -11f, -14f),
            blurOpacities = listOf(1f, 0.9f, 1f, 1f),
            fillBlurRadius = 75f, fillLightenOpacity = 0.675f,
            faceBlack = 0.4f, faceWhite = 1.03f, faceSaturation = 1.2f,
            faceFill = listOf(0.5019608f, 0.5019608f, 0.5019608f, 0.08f),
            faceMaxLuma = 0.96f,
            clampLimit = 1f + 0.06960883f,
            postFilter = true,
            atlasSigmasDp = listOf(GlassMaterial.blurRadiusLowDp, GlassMaterial.blurRadiusHighDp,
                GlassMaterial.blurRadiusFillDp),
            atlasLevels = listOf(13.5f, 15f),
            lowLevelSharp = false,
        )

        fun sheet(shortSideDp: Float, dark: Boolean = false, scale: Float = 1f,
            captureScale: Float = SHEET_CAPTURE_SCALE): GlassProfile {
            require(shortSideDp.isFinite() && shortSideDp > 0f && scale.isFinite() && scale > 0f)
            val t = ((shortSideDp - SHEET_COMPACT_SIDE) / (SHEET_MEDIUM_SIDE - SHEET_COMPACT_SIDE)).coerceIn(0f, 1f)
            fun mix(compact: Float, medium: Float) = compact + (medium - compact) * t
            val blurRadius = mix(3.75f, 4f) * scale
            val fillRadius = 8f * scale
            return GlassProfile(
                kind = GlassMaterialKind.SHEET,
                refractionThreshold0 = -1f * scale, refractionThreshold1 = 0f, refractionOpacity = 0.6f,
                blurRadius = blurRadius,
                blurDistances = listOf(-shortSideDp / 2f * scale, -1f * scale, 0f, 0f),
                blurOpacities = listOf(1f, 0.5f, 0.5f, 1f),
                fillBlurRadius = fillRadius,
                fillLightenOpacity = if (dark) 0f else 0.675f,
                fillDarkenOpacity = if (dark) 0.675f else 0f,
                faceBlack = if (dark) 0.125f else 0.4f, faceWhite = if (dark) 1.125f else 1.03f,
                faceSaturation = if (dark) 1.3f else 1.2f,
                faceFill = if (dark) listOf(0.125f, 0.125f, 0.125f, 0f) else listOf(1f, 1f, 1f, 0f),
                faceMaxLuma = if (dark) 0.45f else 0.94f,
                clampLimit = 1f + 1.2f,
                postFilter = false,
                atlasSigmasDp = listOf(mipSigmaDp(blurRadius / 2f, captureScale),
                    mipSigmaDp(blurRadius, captureScale), mipSigmaDp(fillRadius, captureScale))
                    .map { it / 0.57735026f },
                atlasLevels = listOf(blurRadius / 2f, blurRadius),
                lowLevelSharp = false,
                ringShadowOpacity = 0.06f, ringShadowRadius = 5f * scale, ringShadowStroke = 4f * scale, ringShadowMask = 1f,
                ringShadowOffsetY = 8f * scale,
                shadowOpacity = if (dark) mix(0.565f, 0.6f) else mix(0.3775f, 0.4f),
                shadowRadius = mix(22.75f, 24f) * scale, shadowOffsetY = 8f * scale, shadowFaceOpacity = 0.3f,
                rimLight = 1f, rimKeySpread = (Math.PI / 2).toFloat(),
                bleedOpacity = 0f,
            )
        }

        fun surface(shortSideDp: Float, dark: Boolean = false, ovalization: Float = 0.5f,
            captureScale: Float = SHEET_CAPTURE_SCALE): GlassProfile {
            require(shortSideDp.isFinite() && shortSideDp > 0f)
            val s = shortSideDp
            val t = surfaceMix(s)
            val base = regular(s, dark = dark)
            val blurRadius = 5f
            val fillRadius = 8f
            val fillSigma = mipSigmaDp(fillRadius, captureScale)
            val bleedSigma = fillSigma * 0.35f * s / fillRadius
            val edge = maxOf(blurRadius * t / 2f, 0.05f); val middle = maxOf(blurRadius * t, 0.1f)
            return base.copy(
                blurOpacities = listOf(t, t / 2f, 0.5f, 1f),
                blurDistances = listOf(-s / 2f, -1f, 0f, 0f),
                atlasSigmasDp = listOf(mipSigmaDp(edge, captureScale), mipSigmaDp(middle, captureScale), fillSigma)
                    .map { it / 0.57735026f },
                atlasLevels = listOf(edge, middle), interiorSpreadTexels = 0f,
                faceMaxLuma = if (!dark) 0.94f else maxOf(0.6f - 0.45f * t, 0.45f),
                shadowOpacity = 0.04f + (if (dark) 0.70f else 0.45f) * t,
                shadowRadius = 4f + 25f * t,
                bleedOpacity = if (dark) t else 0.625f * t,
                bleedAmount = 0.35f * s, bleedHeight = 0.35f * s,
                bleedSpreadDp = kotlin.math.sqrt(maxOf(bleedSigma * bleedSigma - fillSigma * fillSigma, 0f)),
                wideLevel = 0f,
                rimKeySpread = Math.toRadians(80.0 + 10.0 * ((s - 96f) / 96f).coerceIn(0f, 1f)).toFloat(),
                gradientOvalization = ovalization,
            )
        }

        fun surfaceMix(shortSideDp: Float): Float = ((shortSideDp - 64f) / 120f).coerceIn(0f, 0.8f)

        fun mipSigmaDp(radius: Float, captureScale: Float): Float {
            if (radius <= 0f) return 0f
            val texel = 1f / (captureScale * 3f)
            val level = kotlin.math.log2(maxOf(radius * 1.6f * 3f, 1f))
            val n = kotlin.math.floor(level); val w = level - n
            fun sigma(l: Float) = Math.pow(2.0, l.toDouble()).toFloat() * texel / 2f
            val variance = (1f - w) * sigma(n) * sigma(n) + w * sigma(n + 1f) * sigma(n + 1f)
            return 0.948f * kotlin.math.sqrt(variance)
        }

        const val SHEET_COMPACT_SIDE = 154f
        const val SHEET_MEDIUM_SIDE = 390f
        private const val TILE_SIGMA = 0.8f
        const val SHEET_CAPTURE_SCALE = 1f / 3f

        fun regular(heightDp: Float, button: Boolean = false, dark: Boolean = false): GlassProfile {
            require(heightDp.isFinite() && heightDp > 0f)
            val t = sizeMix(heightDp)
            fun mix(small: Float, large: Float) = small + (large - small) * t
            val blurRadius = 5f
            val fillRadius = 8f
            val edge = blurRadius * mix(0f, 0.06666667f); val middle = blurRadius * mix(0f, 0.1333333f)
            return GlassProfile(
                kind = if (button) GlassMaterialKind.BUTTON else GlassMaterialKind.REGULAR,
                refractionThreshold0 = -1f, refractionThreshold1 = 0f, refractionOpacity = 0.6f,
                blurRadius = blurRadius,
                blurDistances = listOf(-heightDp / 2f, -1f, 0f, 0f),
                blurOpacities = listOf(mix(0f, 0.1333333f), mix(0f, 0.06666667f), 0.5f, 1f),
                fillBlurRadius = fillRadius,
                fillLightenOpacity = if (dark) 0f else 0.675f,
                fillDarkenOpacity = if (dark) 0.675f else 0f,
                faceBlack = if (dark) 0.125f else 0.4f, faceWhite = if (dark) 1.125f else 1.03f,
                faceSaturation = if (dark) 1.3f else 1.2f,
                faceFill = if (dark) listOf(0.125f, 0.125f, 0.125f, 0f) else listOf(1f, 1f, 1f, 0f),
                faceMaxLuma = if (!dark) 0.94f else mix(0.6f, 0.54f),
                clampLimit = 1f + 1.2f,
                postFilter = false,
                atlasSigmasDp = (if (t > 0f) listOf(mipSigmaDp(edge, GLASS_EFFECT_CAPTURE_SCALE), mipSigmaDp(middle, GLASS_EFFECT_CAPTURE_SCALE))
                    else listOf(0f, iosMipSigmaDp(blurRadius))).plus(iosMipSigmaDp(fillRadius)).map { it / 0.57735026f },
                atlasLevels = if (t > 0f) listOf(edge, middle) else listOf(0f, blurRadius),
                wideLevel = if (t > 0f) fillRadius else 0f,
                lowLevelSharp = false,
                interiorSpreadTexels = if (t > 0f) 0f else INTERIOR_TENT_TEXELS,
                gradientOvalization = if (t > 0f) OVALIZATION else 0f,
                ringShadowOpacity = 0.06f, ringShadowRadius = 5f, ringShadowStroke = 4f, ringShadowMask = 1f,
                ringShadowOffsetY = 8f,
                shadowOpacity = mix(0.04f, if (dark) 0.1333333f else 0.1f), shadowRadius = mix(4f, 7.333333f), shadowOffsetY = 8f,
                shadowFaceOpacity = 0.3f,
                rimLight = if (button) KeyFillHighlight.GAIN else 1f,
                bleedOpacity = mix(0f, if (dark) 0.1333333f else 0.08333334f),
                bleedAmount = 0.35f * heightDp, bleedHeight = 0.35f * heightDp,
                bleedSpreadDp = bleedSpreadDp(0.35f * heightDp, fillRadius),
                bleedDistance0 = 1f, bleedDistance1 = 0f,
                bleedDarkenBlend = !dark,
                bleedBlack = if (dark) 0.125f else 0.9f, bleedWhite = if (dark) 0.5f else 1f,
                bleedSaturation = if (dark) 1f else 1.2f,
            )
        }

        private const val OVALIZATION = 0.5f

        const val GLASS_EFFECT_CAPTURE_SCALE = 0.5f

        fun buttonStyle(heightDp: Float, dark: Boolean = false): GlassProfile =
            regular(heightDp, button = true, dark = dark).copy(gradientOvalization = BUTTON_STYLE_OVALIZATION)

        const val BUTTON_STYLE_OVALIZATION = 0.5f

        fun sizeMix(heightDp: Float): Float = ((heightDp - 64f) / 16f).coerceIn(0f, 1f)

        fun of(kind: GlassMaterialKind, heightDp: Float, dark: Boolean = false): GlassProfile = when (kind) {
            GlassMaterialKind.SHEET -> sheet(heightDp, dark)
            GlassMaterialKind.REGULAR -> regular(heightDp, dark = dark)
            GlassMaterialKind.BUTTON -> regular(heightDp, button = true, dark = dark)
            GlassMaterialKind.CLEAR -> clear(heightDp)
        }

        fun clear(shortSideDp: Float): GlassProfile {
            require(shortSideDp.isFinite() && shortSideDp > 0f)
            return GlassProfile(
                kind = GlassMaterialKind.CLEAR,
                refractionThreshold0 = -1f, refractionThreshold1 = 0f, refractionOpacity = 0f,
                blurRadius = 0f,
                blurDistances = listOf(-shortSideDp / 2f, -1f, 0f, 0f),
                blurOpacities = listOf(0f, 0f, 0f, 0f),
                fillBlurRadius = 0f,
                fillLightenOpacity = 0f, fillDarkenOpacity = 0f, fillNormalOpacity = 0f,
                faceBlack = 0.125f, faceWhite = 1.08f, faceSaturation = 1.06f,
                faceFill = listOf(1f, 1f, 1f, 0f),
                faceMaxLuma = 1f,
                clampLimit = 1f + 1.2f,
                postFilter = false,
                atlasSigmasDp = listOf(0f, iosMipSigmaDp(5f), iosMipSigmaDp(8f)).map { it / 0.57735026f },
                atlasLevels = listOf(0f, 5f),
                lowLevelSharp = false,
                interiorSpreadTexels = INTERIOR_TENT_TEXELS,
                gradientOvalization = 0f,
                ringShadowOpacity = 0f, ringShadowRadius = 0f, ringShadowStroke = 0f, ringShadowMask = 0f, ringShadowOffsetY = 0f,
                shadowOpacity = 0f, shadowRadius = 0f, shadowOffsetY = 8f,
                shadowFaceOpacity = 0.1f,
                rimLight = 1f,
                rimMatrix = CLEAR_RIM_MATRIX,
                bleedOpacity = 0f, bleedAmount = 0f, bleedHeight = 1f,
                bleedDistance0 = 1f, bleedDistance1 = 0f,
                bleedDarkenBlend = true,
                bleedBlack = 0.75f, bleedWhite = 1f, bleedSaturation = 1.2f,
            )
        }

        internal fun controlCenter(shortSideDp: Float): GlassProfile = clear(shortSideDp).copy(
            refractionOpacity = 0.3f,
            blurDistances = listOf(-0.46667f * shortSideDp, -1f, 0f, 0f),
            faceBlack = 0.2f, faceWhite = 1.1f, faceSaturation = 1.6f,
        )

        private val CLEAR_RIM_MATRIX = listOf(
            1.3191999f, -0.047799997f, -0.0047f, 0.19999999f,
            -0.0142f, 1.2856f, -0.0047999998f, 0.19999999f,
            -0.0142f, -0.047599997f, 1.3284999f, 0.19999999f)
    }
}

internal const val KEY_SPREAD_GLASS_EFFECT = 1.3962634f

private const val HIGHLIGHT_BAND = 0.5333333f

internal fun GlassOptics.Companion.regularSpread(dark: Boolean): Float =
    cos(if (dark) 1.308997f else 1.850049f)

internal fun GlassOptics.Companion.regular(heightDp: Float, button: Boolean = false, dark: Boolean = false): GlassOptics = GlassOptics(
    innerAmount = -heightDp / 2f,
    innerHeight = heightDp / 4f,
    outerAmount = 16f + 4f * GlassProfile.sizeMix(heightDp),
    outerHeight = 16f,
    highlightAngle = 90f,
    highlightHeight = HIGHLIGHT_BAND,
    highlightSpread = GlassOptics.regularSpread(dark),
    highlightAmount = 1f / 0.4f - 2f,
    highlightOffset = -HIGHLIGHT_BAND,
    highlightBias = -0.3f,
)

internal fun GlassOptics.Companion.surface(shortSideDp: Float, dark: Boolean = false): GlassOptics =
    regular(minOf(shortSideDp, 80f), dark = dark).copy(
        innerAmount = -minOf(shortSideDp / 2f, 60f),
        innerHeight = minOf(shortSideDp / 4f, 20f),
        outerAmount = maxOf(16f, shortSideDp / 4f),
        outerHeight = maxOf(16f, shortSideDp / 5f),
    )

internal fun GlassOptics.Companion.clear(shortSideDp: Float): GlassOptics = GlassOptics(
    innerAmount = -minOf(0.65f * shortSideDp, 60f),
    innerHeight = minOf(0.36f * shortSideDp, 20f).coerceAtLeast(0.25f),
    outerAmount = minOf(0.2f * shortSideDp, 96f),
    outerHeight = (0.125f * shortSideDp).coerceIn(0.25f, 64f),
    highlightAngle = 90f,
    highlightHeight = HIGHLIGHT_BAND,
    highlightSpread = cos(1.308997f),
    highlightAmount = 1f / 0.4f - 2f,
    highlightOffset = -HIGHLIGHT_BAND,
    highlightBias = -0.3f,
)

internal fun GlassOptics.Companion.controlCenter(shortSideDp: Float): GlassOptics = clear(shortSideDp).copy(
    innerAmount = -60f, innerHeight = minOf(0.116667f * shortSideDp, 20f).coerceAtLeast(0.25f),
    outerAmount = minOf(0.173333f * shortSideDp, 96f), outerHeight = (0.116667f * shortSideDp).coerceIn(0.25f, 64f),
    highlightBias = -0.35f,
)

internal fun GlassOptics.scaled(s: Float): GlassOptics = if (s == 1f) this else copy(innerAmount = innerAmount * s,
    innerHeight = maxOf(innerHeight * s, 0.25f), outerAmount = outerAmount * s, outerHeight = maxOf(outerHeight * s, 0.25f),
    highlightHeight = highlightHeight * s, highlightOffset = highlightOffset * s)

internal fun GlassOptics.withPresence(p: Float, depth: Float = p): GlassOptics = if (p >= 1f && depth >= 1f) this else {
    val q = p.coerceIn(0f, 1f); val r = depth.coerceIn(0f, 1f)
    copy(innerAmount = innerAmount * r, innerHeight = maxOf(innerHeight * r, 0.25f),
        outerAmount = outerAmount * q, outerHeight = maxOf(outerHeight * q, 0.25f),
        highlightHeight = highlightHeight * q, highlightOffset = highlightOffset * q,
        highlightSpread = kotlin.math.cos(1.308997f + (kotlin.math.acos(highlightSpread) - 1.308997f) * q))
}

internal fun GlassOptics.meltingFrom(from: GlassOptics, p: Float, depth: Float = p): GlassOptics {
    val q = p.coerceIn(0f, 1f); val r = depth.coerceIn(0f, 1f)
    if (q >= 1f && r >= 1f) return this
    if (q <= 0f && r <= 0f) return from
    fun mix(a: Float, b: Float, x: Float) = a + (b - a) * x
    return copy(innerAmount = mix(from.innerAmount, innerAmount, q), innerHeight = mix(from.innerHeight, innerHeight, q),
        outerAmount = mix(from.outerAmount, outerAmount, r), outerHeight = mix(from.outerHeight, outerHeight, r),
        highlightSpread = mix(from.highlightSpread, highlightSpread, q), highlightBias = mix(from.highlightBias, highlightBias, q))
}

internal fun GlassOptics.Companion.sheet(scale: Float = 1f, dark: Boolean = false): GlassOptics = GlassOptics(
    innerAmount = -60f * scale,
    innerHeight = 20f * scale,
    outerAmount = 0f, outerHeight = 0.25f,
    highlightAngle = 90f,
    highlightHeight = HIGHLIGHT_BAND,
    highlightSpread = GlassOptics.regularSpread(dark),
    highlightAmount = 1f / 0.4f - 2f,
    highlightOffset = -HIGHLIGHT_BAND,
    highlightBias = -0.3f,
)

internal fun GlassOptics.forAppearance(kind: GlassMaterialKind, dark: Boolean): GlassOptics =
    if (kind == GlassMaterialKind.SHEET || !dark) this else copy(highlightSpread = GlassOptics.regularSpread(true))

internal fun GlassOptics.forHeight(kind: GlassMaterialKind, fromHeightDp: Float, toHeightDp: Float): GlassOptics =
    if (kind == GlassMaterialKind.SHEET || fromHeightDp == toHeightDp) this
    else copy(innerAmount = innerAmount * toHeightDp / fromHeightDp, innerHeight = innerHeight * toHeightDp / fromHeightDp)
