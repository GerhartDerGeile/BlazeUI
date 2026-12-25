package io.github.gerhartdergeile.blazeui

import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize

internal class GlassRenderer(
    private val atlas: GraphicsLayer,
    private val low: GraphicsLayer,
    private val high: GraphicsLayer,
    private val fill: GraphicsLayer,
    private val diagnostic: Int = 0,
    optics: GlassOptics = GlassOptics(),
    profile: GlassProfile = GlassProfile.mapsSheet,
    private val tint: GlassTint? = null,
) {
    private var lowOnlyForced = false

    internal constructor(
        atlas: GraphicsLayer,
        low: GraphicsLayer,
        diagnostic: Int,
        optics: GlassOptics,
        profile: GlassProfile,
        tint: GlassTint?,
    ) : this(atlas, low, low, low, diagnostic, optics, profile, tint) {
        lowOnlyForced = true
    }
    private var profile = profile
    private var optics = optics
    private var parts: GlassShaderParts? = null
    private var shader: android.graphics.RuntimeShader? = null
    private val shaders = HashMap<GlassShaderParts, android.graphics.RuntimeShader>()
    internal var tileShaders: ControlShaderPool? = null

    internal fun releaseTileShaders() {
        val pool = tileShaders ?: return
        shaders.forEach { (key, value) -> pool.recycle(key, value) }
        shaders.clear()
        shader = null
        parts = null
        lastGeometry = null
        tileShaders = null
    }

    private fun useShader(wanted: GlassShaderParts) {
        if (wanted == parts) return
        val cached = shaders[wanted] ?: tileShaders?.take(wanted)?.also { shaders[wanted] = it }
        shader = cached?.also { GlassMaterial.applyMaterial(it, optics, profile, tint) }
            ?: GlassMaterial.createShader(wanted, diagnostic, optics, profile, tint).also { shaders[wanted] = it }
        parts = wanted
        lastGeometry = null
    }

    fun setMaterial(profile: GlassProfile, optics: GlassOptics, tiles: Boolean = false) {
        if (tiles) tileSigmas = profile.atlasSigmasDp
        if (profile == this.profile && optics == this.optics) return
        this.profile = profile; this.optics = optics
        shader?.let { GlassMaterial.applyMaterial(it, optics, profile, tint) }
        lastGeometry = null
    }
    fun setMaterial(material: Pair<GlassProfile, GlassOptics>) = setMaterial(material.first, material.second)

    internal fun forgetTiles() { lastSize = IntSize.Zero }
    private var lastDensity = 0f
    private var tileSigmas = profile.atlasSigmasDp
    private var lastSigmas: List<Float>? = null
    private var lastBackdropVersion = Long.MIN_VALUE
    private var lastSize = IntSize.Zero
    private var lastGeometry: List<Float>? = null
    private var lastDim = 0f
    private var lastLowOnly = false
    private var lastOrigin = IntOffset.Zero
    private var window: IntRect? = null
    private var lastSoft: List<Float>? = null
    private var lastField: GlassPathField? = null
    private val softShader by lazy { android.graphics.RuntimeShader(GLASS_SOFT_FIELD_AGSL) }
    private val softPaint = android.graphics.Paint().apply { isDither = false; isAntiAlias = false; blendMode = android.graphics.BlendMode.SRC }
    private val bitmapPaint = android.graphics.Paint().apply { isDither = false; isAntiAlias = false; isFilterBitmap = false; blendMode = android.graphics.BlendMode.SRC }

    private fun DrawScope.readReachPx(): Float {
        val o = optics; val p = profile
        val m = kotlin.math.sqrt(o.m00 * o.m00 + o.m01 * o.m01 + o.m10 * o.m10 + o.m11 * o.m11)
        val shiftDp = m * maxOf(kotlin.math.abs(o.innerAmount) + kotlin.math.abs(o.dispersionAmount),
            kotlin.math.abs(o.outerAmount), kotlin.math.abs(p.bleedAmount))
        fun step(radiusDp: Float) = 0.25f * kotlin.math.log2(maxOf(radiusDp * density, 1f))
        val tapsPx = 2f * step(maxOf(p.blurRadius, p.fillBlurRadius)) + 2f * maxOf(p.interiorSpreadTexels, 0f) + 2f
        return (shiftDp + kotlin.math.abs(p.bleedSpreadDp)) * density + tapsPx
    }

    fun draw(scope: DrawScope, backdrop: GraphicsLayer, rect: Rect, topRadiusPx: Float,
        bottomRadiusPx: Float = topRadiusPx, backdropVersion: Long = 0L,
        viewport: androidx.compose.ui.geometry.Size? = null,
        shapeScaleX: Float = 1f, shapeScaleY: Float = 1f,
        union: GlassShapeUnion? = null,
        backdropDim: Float = 0f,
        arrow: GlassArrow? = null,
        windowed: Boolean = true,
        field: GlassPathField? = null,
        more: List<GlassShapeUnion> = emptyList(),
        rimLight: Float = 1f,
        reserve: androidx.compose.ui.geometry.Size? = null,
        shade: GlassShade? = null,
        reflection: GlassReflection? = null) = with(scope) {
        require(field == null || (union == null && arrow == null)) { "a free outline cannot be merged yet" }
        require(more.isEmpty() || union != null) { "more shapes need a union" }
        require(more.size <= MAX_MORE_SHAPES) { "at most ${MAX_MORE_SHAPES + 2} shapes in one glass" }
        @Suppress("NAME_SHADOWING") val windowed = windowed && field == null
        val fullW = (viewport ?: size).width.toInt()
        val fullH = (viewport ?: size).height.toInt()
        if (fullW <= 0 || fullH <= 0) return@with
        val ringDp = if (profile.ringShadowOpacity > 0f && profile.ringShadowMask < 1f)
            profile.ringShadowOffsetY + profile.ringShadowStroke + 3f * profile.ringShadowRadius + 1f else 0f
        val margin = maxOf(if (profile.shadowOpacity > 0f) (profile.shadowOffsetY + 3f * profile.shadowRadius + 1f) * density else 1f + density,
            ringDp * density)
        val bounds = (listOfNotNull(union) + more).fold(rect) { b, it -> b.copy(left = minOf(b.left, it.rect.left),
            top = minOf(b.top, it.rect.top), right = maxOf(b.right, it.rect.right), bottom = maxOf(b.bottom, it.rect.bottom)) }
            .let { b -> if (arrow == null) b else b.copy(top = minOf(b.top, arrow.tip.y), bottom = maxOf(b.bottom, arrow.tip.y)) }
        val exact = field == null && arrow == null && reflection == null && ringDp == 0f && shapeScaleX == 1f && shapeScaleY == 1f &&
            (union == null || (union.softnessDp <= 1f && (union.scaleX ?: 1f) == 1f && (union.scaleY ?: 1f) == 1f))
        val margins = if (!exact) GlassDrawMargins(margin, margin, margin)
            else GlassDrawMargins.of(profile, optics, union?.smoothnessDp ?: 0f, if (union == null) 0 else 1 + more.size, density, margin)
        val lowOnly = lowOnlyForced || (profile.readsLowLevelOnly && diagnostic == 0)
        val origin = if (!windowed) IntOffset.Zero else {
            val sigma = if (lowOnly) maxOf(tileSigmas[0], profile.atlasSigmasDp[0]) else maxOf(tileSigmas.max(), profile.atlasSigmasDp.max())
            val sigmaPx = 0.57735026f * sigma * density + 2f
            val reach = maxOf(margin, readReachPx() + 4f * sigmaPx) + 1f
            val need = IntRect((((bounds.left - reach) / 4f).toInt() * 4).coerceAtLeast(0),
                (((bounds.top - reach) / 4f).toInt() * 4).coerceAtLeast(0),
                kotlin.math.ceil(bounds.right + reach).toInt().coerceAtMost(fullW),
                kotlin.math.ceil(bounds.bottom + reach).toInt().coerceAtMost(fullH))
            val current = window
            window = if (reserve != null) {
                val ww = maxOf(need.width, (reserve.width + 2 * reach).toInt() + 4).coerceAtMost(fullW)
                val wh = maxOf(need.height, (reserve.height + 2 * reach).toInt() + 4).coerceAtMost(fullH)
                val at = IntOffset(minOf(need.left, (fullW - ww) / 4 * 4), minOf(need.top, (fullH - wh) / 4 * 4))
                IntRect(at, IntSize(if (fullW - at.x - ww < 4) fullW - at.x else ww, if (fullH - at.y - wh < 4) fullH - at.y else wh))
            } else if (current == null) need else IntRect(minOf(current.left, need.left), minOf(current.top, need.top),
                maxOf(current.right, need.right), maxOf(current.bottom, need.bottom))
            window!!.topLeft
        }
        val w = if (windowed) window!!.width else fullW
        val h = if (windowed) window!!.height else fullH
        if (w <= 0 || h <= 0) return@with
        val ox = origin.x.toFloat(); val oy = origin.y.toFloat()
        val half = IntSize((w + 1) / 2, (h + 1) / 2)
        val quarter = IntSize((w + 3) / 4, (h + 3) / 4)
        val layers = if (lowOnly) listOf(low) else listOf(low, high, fill)
        val scales = listOf(0.5f, 0.5f, 0.25f)
        val radii = tileSigmas
        if (lastDensity != density || lastSigmas != radii) {
            layers.forEachIndexed { index, layer ->
                val radius = radii[index] * density * scales[index]
                layer.renderEffect = if (radius > 0f) RenderEffect.createBlurEffect(radius, radius,
                    Shader.TileMode.CLAMP).asComposeRenderEffect() else null
            }
            lastDensity = density
            lastSigmas = radii
            lastSize = IntSize.Zero
        }
        val resized = lastSize != IntSize(w, h) || lastOrigin != origin || lastLowOnly != lowOnly
        lastLowOnly = lowOnly
        val newBackdrop = resized || lastBackdropVersion != backdropVersion
        if (newBackdrop) {
            layers.forEachIndexed { index, layer ->
                layer.record(androidx.compose.ui.unit.Density(density, fontScale), layoutDirection, if (index == 2) quarter else half) {
                    scale(scales[index], scales[index], pivot = androidx.compose.ui.geometry.Offset.Zero) {
                        translate(-ox, -oy) { drawLayer(backdrop) }
                    }
                }
            }
        }
        val softRect = union?.takeIf { it.softnessDp > 1f }?.rect?.translate(-ox, -oy)
        val softStep = if ((union?.softnessDp ?: 0f) >= 4f) 4f else 2f
        val softSize = IntSize(kotlin.math.ceil(w / softStep).toInt(), kotlin.math.ceil(h / softStep).toInt())
        val softAt = androidx.compose.ui.geometry.Offset((w + half.width).toFloat(), quarter.height.toFloat())
        val fieldAt = softAt
        val soft = if (softRect == null) null else listOf(rect.left - ox, rect.top - oy, rect.right - ox, rect.bottom - oy,
            topRadiusPx, softRect.left, softRect.top, softRect.right, softRect.bottom, union.topRadiusPx,
            union.softnessDp * density, softStep)
        if (soft != null && soft != lastSoft) {
            val f = softShader
            f.setFloatUniform("a", (soft[0] + soft[2]) / 2, (soft[1] + soft[3]) / 2, (soft[2] - soft[0]) / 2, (soft[3] - soft[1]) / 2)
            f.setFloatUniform("b", softRect!!.center.x, softRect.center.y, softRect.width / 2, softRect.height / 2)
            f.setFloatUniform("radii", topRadiusPx, union.topRadiusPx)
            f.setFloatUniform("sigma", union.softnessDp * density)
            f.setFloatUniform("rasterStep", softStep)
        }
        if (newBackdrop || backdropDim != lastDim || (soft != null && soft != lastSoft) || field !== lastField) {
            val extra = if (soft != null) maxOf(quarter.width, half.width)
                else if (field != null) maxOf(quarter.width, field.widthTexels) else if (lowOnly) 0 else quarter.width
            val below = if (soft != null) half.height else field?.heightTexels ?: 0
            atlas.record(androidx.compose.ui.unit.Density(density, fontScale), layoutDirection,
                IntSize(w + half.width + extra, maxOf(h, 2 * half.height, quarter.height + below))) {
                clipRect(0f, 0f, w.toFloat(), h.toFloat()) { translate(-ox, -oy) { drawLayer(backdrop) } }
                fun tile(layer: GraphicsLayer, x: Float, y: Float, dimensions: IntSize) {
                    clipRect(x, y, x + dimensions.width, y + dimensions.height) {
                        translate(x, y) { drawLayer(layer) }
                    }
                }
                tile(low, w.toFloat(), 0f, half)
                if (!lowOnly) {
                    tile(high, w.toFloat(), half.height.toFloat(), half)
                    tile(fill, (w + half.width).toFloat(), 0f, quarter)
                }
                if (backdropDim > 0f) drawRect(androidx.compose.ui.graphics.Color.Black.copy(alpha = backdropDim))
                if (field != null) drawContext.canvas.nativeCanvas.drawBitmap(field.bitmap.asAndroidBitmap(), fieldAt.x, fieldAt.y, bitmapPaint)
                if (soft != null) translate(softAt.x, softAt.y) {
                    softPaint.shader = softShader
                    drawContext.canvas.nativeCanvas.drawRect(0f, 0f, softSize.width.toFloat(), softSize.height.toFloat(), softPaint)
                }
            }
            lastSoft = soft
            lastField = field
            lastSize = IntSize(w, h)
            lastOrigin = origin
            lastBackdropVersion = backdropVersion
            lastDim = backdropDim
        }
        val rect = rect.translate(-ox, -oy)
        val union = union?.let { it.copy(rect = it.rect.translate(-ox, -oy)) }
        val more = more.map { it.copy(rect = it.rect.translate(-ox, -oy)) }
        val arrow = arrow?.let { it.copy(tip = it.tip - androidx.compose.ui.geometry.Offset(ox, oy)) }
        val geometry = listOf(w.toFloat(), h.toFloat(), density, rect.left, rect.top,
            rect.right, rect.bottom, topRadiusPx, bottomRadiusPx, shapeScaleX, shapeScaleY,
            union?.rect?.left ?: 0f, union?.rect?.top ?: 0f, union?.rect?.right ?: 0f, union?.rect?.bottom ?: 0f,
            union?.topRadiusPx ?: 0f, union?.bottomRadiusPx ?: 0f, union?.smoothnessDp ?: -1f, union?.softnessDp ?: 0f,
            union?.scaleX ?: shapeScaleX, union?.scaleY ?: shapeScaleY, (union?.tintShape ?: 0).toFloat(),
            arrow?.tip?.x ?: 0f, arrow?.tip?.y ?: 0f, arrow?.scale ?: 0f, if (arrow?.down == false) -1f else 1f,
            field?.hashCode()?.toFloat() ?: 0f, rimLight, shade?.rect?.left ?: 0f, shade?.rect?.top ?: 0f, shade?.rect?.right ?: 0f,
            shade?.rect?.bottom ?: 0f, shade?.softnessPx ?: 0f, shade?.cover ?: 0f) + (reflection?.values() ?: emptyList()) + more.flatMap { listOf(it.rect.left, it.rect.top, it.rect.right,
            it.rect.bottom, it.topRadiusPx, it.bottomRadiusPx, if (it.tinted) 1f else 0f) }
        useShader(GlassShaderParts.of(diagnostic, optics, profile, tint, union, more.isNotEmpty(), arrow != null, field != null, shade != null, reflection != null))
        val shader = shader!!
        val fieldOrigin = if (field == null) androidx.compose.ui.geometry.Offset.Zero
            else rect.topLeft + (field.origin - field.bounds.topLeft)
        if (lastGeometry != geometry) {
            shader.setFloatUniform("viewport", w.toFloat(), h.toFloat())
            GlassMaterial.setRimLight(shader, profile, rimLight)
            shader.setFloatUniform("blurTileSize", half.width.toFloat(), half.height.toFloat())
            shader.setFloatUniform("fillTileSize", quarter.width.toFloat(), quarter.height.toFloat())
            shader.setFloatUniform("density", density)
            shader.setFloatUniform("centerPx", rect.center.x, rect.center.y)
            shader.setFloatUniform("halfSizePx", rect.width / 2, rect.height / 2)
            shader.setFloatUniform("cornerRadiiPx", topRadiusPx, bottomRadiusPx)
            shader.setFloatUniform("shapeScale", shapeScaleX, shapeScaleY)
            val u = union?.rect
            shader.setFloatUniform("union2", u?.center?.x ?: 0f, u?.center?.y ?: 0f, (u?.width ?: 0f) / 2, (u?.height ?: 0f) / 2)
            shader.setFloatUniform("union2Radii", union?.topRadiusPx ?: 0f, union?.bottomRadiusPx ?: 0f)
            shader.setFloatUniform("unionSmooth", union?.smoothnessDp ?: -1f)
            shader.setFloatUniform("unionSoft", union?.softnessDp ?: 0f)
            if (field != null) {
                shader.setFloatUniform("softFieldInfo", fieldAt.x, fieldAt.y, field.stepPx, field.rangePx / 4f)
                shader.setFloatUniform("softFieldSize", field.widthTexels.toFloat(), field.heightTexels.toFloat())
                shader.setFloatUniform("softFieldOrigin", fieldOrigin.x, fieldOrigin.y)
                shader.setFloatUniform("pathField", 1f)
            } else {
                shader.setFloatUniform("softFieldInfo", softAt.x, softAt.y, softStep, (union?.softnessDp ?: 0f) * density)
                shader.setFloatUniform("softFieldSize", softSize.width.toFloat(), softSize.height.toFloat())
                shader.setFloatUniform("softFieldOrigin", 0f, 0f)
                shader.setFloatUniform("pathField", 0f)
            }
            shader.setFloatUniform("unionScale", union?.scaleX ?: shapeScaleX, union?.scaleY ?: shapeScaleY)
            shader.setFloatUniform("unionTint", (union?.tintShape ?: 0).toFloat())
            if (shade != null) {
                shader.setFloatUniform("shadeBox", shade.rect.center.x - ox, shade.rect.center.y - oy, shade.rect.width / 2, shade.rect.height / 2)
                shader.setFloatUniform("shadeInfo", shade.softnessPx, shade.cover)
            }
            if (reflection != null) {
                val b = reflection.box
                shader.setFloatUniform("lightBox", b.center.x - ox, b.center.y - oy, b.width / 2, b.height / 2)
                shader.setFloatUniform("lightShape", reflection.opacity, reflection.narrow, reflection.height, reflection.steep)
                shader.setFloatUniform("lightWave", reflection.sway, reflection.phase)
            }
            val centres = FloatArray(4 * MAX_MORE_SHAPES); val moreRadii = FloatArray(4 * MAX_MORE_SHAPES)
            more.forEachIndexed { i, m ->
                centres[4 * i] = m.rect.center.x; centres[4 * i + 1] = m.rect.center.y
                centres[4 * i + 2] = m.rect.width / 2; centres[4 * i + 3] = m.rect.height / 2
                moreRadii[4 * i] = m.topRadiusPx; moreRadii[4 * i + 1] = m.bottomRadiusPx
                moreRadii[4 * i + 2] = if (m.tinted) 1f else 0f
            }
            shader.setFloatUniform("unionMore", centres)
            shader.setFloatUniform("unionMoreRadii", moreRadii)
            shader.setFloatUniform("unionMoreCount", more.size.toFloat())
            if (arrow != null) {
                val r = GlassArrow.TIP_RADIUS * arrow.scale
                val sign = if (arrow.down) 1f else -1f
                shader.setFloatUniform("arrow", arrow.tip.x, arrow.tip.y - sign * r * density, GlassArrow.SIN, GlassArrow.COS)
                shader.setFloatUniform("arrowShape", r, GlassArrow.FILLET * arrow.scale, sign, 0f)
            } else {
                shader.setFloatUniform("arrow", 0f, 0f, 0f, 1f)
                shader.setFloatUniform("arrowShape", 0f, 0f, 1f, 0f)
            }
            atlas.renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
            lastGeometry = geometry
        }
        translate(ox, oy) {
            clipRect(maxOf(0f, bounds.left - margins.side - ox), maxOf(0f, bounds.top - margins.top - oy),
                minOf(w.toFloat(), bounds.right + margins.side - ox), minOf(h.toFloat(), bounds.bottom + margins.bottom - oy)) { drawLayer(atlas) }
        }
    }
}

internal class GlassDrawMargins(val top: Float, val side: Float, val bottom: Float) {
    companion object {
        fun of(profile: GlassProfile, optics: GlassOptics, smoothnessDp: Float, joins: Int, density: Float, limit: Float): GlassDrawMargins {
            val least = 1f + maxOf(1f, 0.5f - optics.highlightOffset) * density
            fun side(offsetDp: Float): Float {
                val shadow = if (profile.shadowOpacity > 0f) (2f * profile.shadowRadius + offsetDp) * density + 1f else 0f
                return minOf(maxOf(least, shadow) + 0.25f * maxOf(smoothnessDp, 0f) * joins * density, limit)
            }
            return GlassDrawMargins(side(-profile.shadowOffsetY), side(0f), side(profile.shadowOffsetY))
        }
    }
}

internal const val MAX_MORE_SHAPES = 62

internal data class GlassShapeUnion(val rect: Rect, val topRadiusPx: Float, val bottomRadiusPx: Float = topRadiusPx,
    val smoothnessDp: Float,
    val softnessDp: Float = 0f,
    val scaleX: Float? = null, val scaleY: Float? = null,
    val tintShape: Int = 0,
    val tinted: Boolean = false)

internal data class GlassShade(val rect: Rect, val softnessPx: Float, val cover: Float)

internal data class GlassReflection(val box: Rect, val opacity: Float, val narrow: Float, val height: Float, val steep: Float,
    val sway: Float, val phase: Float) {
    internal fun values() = listOf(box.left, box.top, box.right, box.bottom, opacity, narrow, height, steep, sway, phase)
}

internal data class GlassArrow(val tip: androidx.compose.ui.geometry.Offset, val down: Boolean = true, val scale: Float = 1f) {
    companion object {
        const val HEIGHT = 12.75f
        internal const val TIP_RADIUS = 2.4f
        internal const val FILLET = 7.8f
        private const val SLOPE = 0.94f
        internal val COS = 1f / kotlin.math.sqrt(1f + SLOPE * SLOPE)
        internal val SIN = SLOPE * COS
    }
}
