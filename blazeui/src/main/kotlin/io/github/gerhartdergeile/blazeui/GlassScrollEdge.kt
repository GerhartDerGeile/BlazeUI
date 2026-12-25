package io.github.gerhartdergeile.blazeui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow

internal object GlassScrollEdgeSpec {
    const val SIGMA_REPLAY = 16f
    fun replayOpacity(dark: Boolean) = if (dark) 0.6f else 0.5f
    fun fill(dark: Boolean) = if (dark) floatArrayOf(0f, 0.4f, 0.6f) else floatArrayOf(0.25f, 0.6f, 0.4f)
    const val SIGMA_TOP = 4.5f
    const val SIGMA_BOTTOM = 1.6f
    const val SIGMA_FILL = 31.3f
    const val SOFT_BAND_MIN_DP = 120f
    const val SOFT_SIGMA_TOP = 2.7f
    const val SOFT_SIGMA_BOTTOM = 0.6f
    val MATRIX = floatArrayOf(1.1969f, -0.1789f, -0.018f, 0.03f, -0.0531f, 1.0712f, -0.0181f, 0.03f, -0.0532f, -0.1787f, 1.232f, 0.03f)
    val IDENTITY_MATRIX = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f)
    const val KEYLINE_ALPHA = 0.1f
    const val STIFFNESS = 322.273f
    private val MASK = intArrayOf(255, 255, 255, 255, 255, 255, 255, 255, 255, 254, 252, 246, 237, 224, 207, 188, 167, 145, 124,
        106, 90, 78, 69, 65, 63)

    fun mask(fraction: Float): Float {
        val x = (fraction * 24f).coerceIn(0f, 24f); val i = x.toInt().coerceAtMost(23)
        return (MASK[i] + (MASK[i + 1] - MASK[i]) * (x - i)) / 255f
    }

    fun softEnvelope(fraction: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        if (f <= 0.25f) return 1f
        if (f >= 0.95f) return 0f
        val t = (f - 0.25f) / 0.70f
        val s = 1f - t * t * (3f - 2f * t)
        return s.coerceIn(0f, 1f)
    }

    fun topShare(fraction: Float): Float {
        val r = 1.6f * 2.5f * 3f * 0.5f * mask(fraction)
        val lod = max(0f, log2(if (r < 2f) 0.5f * r + 1f else r))
        val texel = 2f / 3f; val q = 4f.pow(lod)
        val variance = texel * texel * (4f * (q - 1f) / 3f + q / 6f + 0.3f)
        val lo = SIGMA_BOTTOM * SIGMA_BOTTOM; val hi = SIGMA_TOP * SIGMA_TOP
        return ((variance - lo) / (hi - lo)).coerceIn(0f, 1f)
    }

    fun softShare(fraction: Float): Float {
        val r = 1.6f * 1.5f * 3f * 0.5f * softEnvelope(fraction)
        val lod = max(0f, log2(if (r < 2f) 0.5f * r + 1f else r))
        val texel = 2f / 3f; val q = 4f.pow(lod)
        val variance = texel * texel * (4f * (q - 1f) / 3f + q / 6f + 0.3f)
        val lo = SOFT_SIGMA_BOTTOM * SOFT_SIGMA_BOTTOM; val hi = SOFT_SIGMA_TOP * SOFT_SIGMA_TOP
        return ((variance - lo) / (hi - lo)).coerceIn(0f, 1f)
    }
}

/** Layers and opacity of one scroll edge effect; see [glassPageSource]. */
@Stable
class BlazeScrollEdgeState internal constructor(internal val layers: List<GraphicsLayer>) {
    internal val opacity = Animatable(0f)
    internal val shader by lazy { RuntimeShader(SHADER) }
    internal var key: List<Float>? = null

    internal companion object {
        const val SHADER = """
uniform shader content;
uniform shader share;
uniform float2 band;
uniform float2 halfTile;
uniform float2 quarterTile;
uniform float3 fill;
uniform float4 cm0;
uniform float4 cm1;
uniform float4 cm2;
uniform float horizontal;
float3 plain(half4 c) { return float3(c.rgb)/max(float(c.a),0.0001); }
half4 main(float2 p) {
    if (p.x>=band.x || p.y>=band.y) return half4(0);
    float3 narrow=plain(content.eval(p));
    float3 wide=plain(content.eval(clamp(p*0.5,float2(0.5),halfTile-0.5)+float2(band.x,0)));
    float3 f=plain(content.eval(clamp(p*0.25,float2(0.5),quarterTile-0.5)+float2(band.x+halfTile.x,0)));
    float coord=horizontal>0.5 ? (p.x/band.x) : (p.y/band.y);
    half4 maskSample=share.eval(float2(coord*128.0,0.5));
    float3 s=mix(narrow,wide,float(maskSample.r));
    float3 rgb=fill.z*min(s,f)+fill.y*max(s,f)+(1.0-fill.y-fill.z)*s;
    rgb=mix(rgb,f,fill.x);
    float4 v=float4(rgb,1);
    float3 outRgb=clamp(float3(dot(v,cm0),dot(v,cm1),dot(v,cm2)),0.0,1.0);
    float alpha=float(maskSample.a);
    return half4(half3(outRgb*alpha),half(alpha));
}
"""
        const val NORMALIZE = """
uniform shader content;
half4 main(float2 p) { half4 c=content.eval(p); return c.a>0.0 ? half4(c.rgb/c.a,1) : half4(0); }
"""
        val shareBitmap: Bitmap by lazy {
            Bitmap.createBitmap(128, 1, Bitmap.Config.ARGB_8888).also { b ->
                for (i in 0 until 128) {
                    val v = (GlassScrollEdgeSpec.topShare((i + 0.5f) / 128f) * 255f + 0.5f).toInt()
                    b.setPixel(i, 0, (255 shl 24) or (v shl 16) or (v shl 8) or v)
                }
            }
        }
        val softShareBitmap: Bitmap by lazy {
            Bitmap.createBitmap(128, 1, Bitmap.Config.ARGB_8888).also { b ->
                for (i in 0 until 128) {
                    val f = (i + 0.5f) / 128f
                    val v = (GlassScrollEdgeSpec.softShare(f) * 255f + 0.5f).toInt()
                    val a = (GlassScrollEdgeSpec.softEnvelope(f) * 255f + 0.5f).toInt()
                    b.setPixel(i, 0, (a shl 24) or (v shl 16) or (v shl 8) or v)
                }
            }
        }
    }
}

/** State for [glassPageSource]. [visible]: the content is scrolled past its top. */
@Composable
fun rememberBlazeScrollEdge(visible: Boolean): BlazeScrollEdgeState = rememberBlazeScrollEdge(visible) { true }

@Composable
internal fun rememberBlazeScrollEdge(visible: Boolean, animates: () -> Boolean): BlazeScrollEdgeState {
    val layers = List(7) { rememberGraphicsLayer() }
    val state = remember { BlazeScrollEdgeState(layers) }
    LaunchedEffect(visible) {
        if (!animates()) state.opacity.snapTo(if (visible) 1f else 0f)
        else state.opacity.animateTo(if (visible) 1f else 0f, spring(1f, GlassScrollEdgeSpec.STIFFNESS, 0.0005f))
    }
    return state
}

/**
 * The page under a bar, with the scroll edge effect over its top [height]: like [glassBackdropSource], so glass above it
 * sees content and effect together. [background] is what lies behind the scrolling content (marked with
 * [glassBackdropSource] inside this element, same origin), which the effect replays blurred over it.
 */
fun Modifier.glassPageSource(page: GlassBackdrop, background: GlassBackdrop, edge: BlazeScrollEdgeState, height: () -> Dp,
    dark: Boolean = false): Modifier = glassPageSource(page, background, edge, height, dark) { GlassTopEdge.Bar }

internal fun Modifier.glassPageSource(page: GlassBackdrop, background: GlassBackdrop, edge: BlazeScrollEdgeState, height: () -> Dp,
    dark: Boolean, kind: () -> GlassTopEdge): Modifier = this
    .marksGlassHost(page)
    .onGloballyPositioned { page.coordinates = it; page.size = it.size }
    .drawWithContent {
        val p = edge.opacity.value
        page.recording = true
        try {
            if (p <= 0f) {
                recordContent(page.layer)
            } else {
                val raw = edge.layers[0]
                recordContent(raw)
                page.layer.record(Density(density, fontScale), layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
                    drawLayer(raw)
                    val k = kind()
                    drawScrollEdge(edge, raw, if (k == GlassTopEdge.StatusBar) null else background.layer,
                        if (k == GlassTopEdge.Soft) maxOf(height(), GlassScrollEdgeSpec.SOFT_BAND_MIN_DP.dp) else height(), dark, p, soft = k != GlassTopEdge.Bar)
                }
            }
        } finally { page.recording = false }
        drawLayer(page.layer)
        drawHiddenGlass(page)
    }

internal fun DrawScope.drawScrollEdge(edge: BlazeScrollEdgeState, raw: GraphicsLayer, background: GraphicsLayer?, height: Dp,
    dark: Boolean, opacity: Float, bottom: Boolean = false, backgroundOffset: Offset = Offset.Zero,
    soft: Boolean = false) {
    val w = size.width.toInt(); val h = ceil(height.toPx() - 0.001f).toInt()
    if (w <= 0 || h <= 0) return
    val d = Density(density, fontScale)
    val half = IntSize((w + 1) / 2, (h + 1) / 2); val quarter = IntSize((w + 3) / 4, (h + 3) / 4)
    val (replay, film, narrow) = edge.layers.subList(1, 4)
    val (wide, fill, atlas) = edge.layers.subList(4, 7)
    val key = listOf(w.toFloat(), h.toFloat(), density, if (dark) 1f else 0f, if (soft) 1f else 0f, 0f)
    if (edge.key != key) {
        configureScrollEdgeEffects(edge, w, h, half, quarter, density, dark, soft, horizontal = false)
        edge.key = key
    }
    val band = IntSize(w, h)
    val shift = if (bottom) size.height - h else 0f
    if (background != null) {
        replay.record(d, layoutDirection, band) {
            if (bottom || backgroundOffset != Offset.Zero) translate(backgroundOffset.x, backgroundOffset.y - shift) { drawLayer(background) }
            else drawLayer(background)
        }
    }
    replay.alpha = GlassScrollEdgeSpec.replayOpacity(dark)
    film.record(d, layoutDirection, band) {
        if (bottom) scale(1f, -1f, Offset(0f, h / 2f)) {
            translate(0f, -shift) { drawLayer(raw) }
            if (background != null) drawLayer(replay)
        } else {
            drawLayer(raw); if (background != null) drawLayer(replay)
        }
    }
    narrow.record(d, layoutDirection, band) { drawLayer(film) }
    wide.record(d, layoutDirection, half) { scale(0.5f, 0.5f, Offset.Zero) { drawLayer(film) } }
    fill.record(d, layoutDirection, quarter) { scale(0.25f, 0.25f, Offset.Zero) { drawLayer(film) } }
    atlas.record(d, layoutDirection, IntSize(w + half.width + quarter.width, h)) {
        fun tile(layer: GraphicsLayer, x: Int, s: IntSize) = clipRect(x.toFloat(), 0f, (x + s.width).toFloat(), s.height.toFloat()) {
            translate(x.toFloat(), 0f) { drawLayer(layer) }
        }
        tile(narrow, 0, band); tile(wide, w, half); tile(fill, w + half.width, quarter)
    }
    atlas.alpha = opacity
    val ink = if (dark) Color.White else Color.Black
    if (bottom) {
        translate(0f, shift) { scale(1f, -1f, Offset(0f, h / 2f)) { clipRect(0f, 0f, w.toFloat(), h.toFloat()) { drawLayer(atlas) } } }
        if (!soft) drawRect(ink.copy(alpha = GlassScrollEdgeSpec.KEYLINE_ALPHA * opacity), Offset(0f, shift), Size(w.toFloat(), 1f))
        return
    }
    clipRect(0f, 0f, w.toFloat(), h.toFloat()) { drawLayer(atlas) }
    if (!soft) drawRect(ink.copy(alpha = GlassScrollEdgeSpec.KEYLINE_ALPHA * opacity), Offset(0f, h - 1f), Size(w.toFloat(), 1f))
}

internal fun DrawScope.drawHorizontalScrollEdge(edge: BlazeScrollEdgeState, raw: GraphicsLayer, background: GraphicsLayer?, width: Dp,
    dark: Boolean, opacity: Float, right: Boolean = false, backgroundOffset: Offset = Offset.Zero,
    soft: Boolean = false) {
    val bw = ceil(width.toPx() - 0.001f).toInt().coerceAtMost(size.width.toInt())
    val bh = size.height.toInt()
    if (bw <= 0 || bh <= 0) return
    val d = Density(density, fontScale)
    val half = IntSize((bw + 1) / 2, (bh + 1) / 2); val quarter = IntSize((bw + 3) / 4, (bh + 3) / 4)
    val (replay, film, narrow) = edge.layers.subList(1, 4)
    val (wide, fill, atlas) = edge.layers.subList(4, 7)
    val key = listOf(bw.toFloat(), bh.toFloat(), density, if (dark) 1f else 0f, if (soft) 1f else 0f, 1f)
    if (edge.key != key) {
        configureScrollEdgeEffects(edge, bw, bh, half, quarter, density, dark, soft, horizontal = true)
        edge.key = key
    }
    val band = IntSize(bw, bh)
    val shift = if (right) size.width - bw else 0f
    if (background != null) {
        replay.record(d, layoutDirection, band) {
            if (right || backgroundOffset != Offset.Zero) translate(backgroundOffset.x - shift, backgroundOffset.y) { drawLayer(background) }
            else drawLayer(background)
        }
    }
    replay.alpha = GlassScrollEdgeSpec.replayOpacity(dark)
    film.record(d, layoutDirection, band) {
        if (right) scale(-1f, 1f, Offset(bw / 2f, 0f)) {
            translate(-shift, 0f) { drawLayer(raw) }
            if (background != null) drawLayer(replay)
        } else {
            drawLayer(raw); if (background != null) drawLayer(replay)
        }
    }
    narrow.record(d, layoutDirection, band) { drawLayer(film) }
    wide.record(d, layoutDirection, half) { scale(0.5f, 0.5f, Offset.Zero) { drawLayer(film) } }
    fill.record(d, layoutDirection, quarter) { scale(0.25f, 0.25f, Offset.Zero) { drawLayer(film) } }
    atlas.record(d, layoutDirection, IntSize(bw + half.width + quarter.width, bh)) {
        fun tile(layer: GraphicsLayer, x: Int, s: IntSize) = clipRect(x.toFloat(), 0f, (x + s.width).toFloat(), s.height.toFloat()) {
            translate(x.toFloat(), 0f) { drawLayer(layer) }
        }
        tile(narrow, 0, band); tile(wide, bw, half); tile(fill, bw + half.width, quarter)
    }
    atlas.alpha = opacity
    val ink = if (dark) Color.White else Color.Black
    if (right) {
        translate(shift, 0f) { scale(-1f, 1f, Offset(bw / 2f, 0f)) { clipRect(0f, 0f, bw.toFloat(), bh.toFloat()) { drawLayer(atlas) } } }
        if (!soft) drawRect(ink.copy(alpha = GlassScrollEdgeSpec.KEYLINE_ALPHA * opacity), Offset(shift, 0f), Size(1f, bh.toFloat()))
        return
    }
    clipRect(0f, 0f, bw.toFloat(), bh.toFloat()) { drawLayer(atlas) }
    if (!soft) drawRect(ink.copy(alpha = GlassScrollEdgeSpec.KEYLINE_ALPHA * opacity), Offset(bw - 1f, 0f), Size(1f, bh.toFloat()))
}

private fun configureScrollEdgeEffects(
    edge: BlazeScrollEdgeState,
    w: Int,
    h: Int,
    half: IntSize,
    quarter: IntSize,
    density: Float,
    dark: Boolean,
    soft: Boolean,
    horizontal: Boolean,
) {
    val (replay, film, narrow) = edge.layers.subList(1, 4)
    val (wide, fill, atlas) = edge.layers.subList(4, 7)
    fun blur(sigmaPt: Float, s: Float): RenderEffect? {
        val r = (sigmaPt * density * s - 0.5f) / 0.57735026f
        return if (r <= 0.1f) null else RenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL)
    }
    replay.renderEffect = blur(GlassScrollEdgeSpec.SIGMA_REPLAY, 1f)?.let { b ->
        RenderEffect.createChainEffect(
            RenderEffect.createRuntimeShaderEffect(RuntimeShader(BlazeScrollEdgeState.NORMALIZE), "content"),
            b).asComposeRenderEffect()
    }
    film.compositingStrategy = CompositingStrategy.Offscreen
    narrow.renderEffect = blur(if (soft) GlassScrollEdgeSpec.SOFT_SIGMA_BOTTOM else GlassScrollEdgeSpec.SIGMA_BOTTOM, 1f)?.asComposeRenderEffect()
    wide.renderEffect = blur(if (soft) GlassScrollEdgeSpec.SOFT_SIGMA_TOP else GlassScrollEdgeSpec.SIGMA_TOP, 0.5f)?.asComposeRenderEffect()
    fill.renderEffect = blur(GlassScrollEdgeSpec.SIGMA_FILL, 0.25f)?.asComposeRenderEffect()
    val m = if (soft) GlassScrollEdgeSpec.IDENTITY_MATRIX else GlassScrollEdgeSpec.MATRIX
    val f = GlassScrollEdgeSpec.fill(dark)
    val bmp = if (soft) BlazeScrollEdgeState.softShareBitmap else BlazeScrollEdgeState.shareBitmap
    edge.shader.apply {
        setInputShader("share", BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            .apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
        setFloatUniform("band", w.toFloat(), h.toFloat())
        setFloatUniform("halfTile", half.width.toFloat(), half.height.toFloat())
        setFloatUniform("quarterTile", quarter.width.toFloat(), quarter.height.toFloat())
        setFloatUniform("fill", f[0], f[1], f[2])
        for (row in 0..2) setFloatUniform("cm$row", m[row * 4], m[row * 4 + 1], m[row * 4 + 2], m[row * 4 + 3])
        setFloatUniform("horizontal", if (horizontal) 1f else 0f)
    }
    atlas.renderEffect = RenderEffect.createRuntimeShaderEffect(edge.shader, "content").asComposeRenderEffect()
}
