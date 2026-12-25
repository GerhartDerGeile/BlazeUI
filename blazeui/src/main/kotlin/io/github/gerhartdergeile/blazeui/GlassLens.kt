package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.RuntimeShader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

internal enum class GlassLensStyle(
    val liftDamping: Float, val liftResponse: Float,
    val unliftDamping: Float, val unliftResponse: Float,
) {
    SMALL(0.544f, 0.24f, 0.7f, 0.5f),
    LARGE(1f, 0.25f, 1f, 0.25f),
}

private fun <T> iosSpring(damping: Float, response: Float) =
    spring<T>(dampingRatio = damping, stiffness = (2.0 * PI / response).pow(2).toFloat())

private const val UNLIFT_FADE_DAMPING = 1f
private const val UNLIFT_FADE_RESPONSE = 0.4f
private const val LENS_HANG_TIME_NS = 220_000_000L

internal fun GlassProfile.Companion.lens(heightDp: Float, style: GlassLensStyle, dark: Boolean = false,
    shadowColor: List<Float> = LensShadow.SWITCH_LIGHT): GlassProfile {
    val large = style == GlassLensStyle.LARGE
    return regular(heightDp, button = true).copy(
        refractionOpacity = 0f,
        blurRadius = 0f,
        lowLevelSharp = true,
        blurDistances = listOf(-10f, 0f, 0f, 0f),
        blurOpacities = listOf(0f, 0f, 0f, 0f),
        fillLightenOpacity = 0f, fillDarkenOpacity = 0f,
        faceBlack = if (large) 0f else 0.1f, faceWhite = 1f, faceSaturation = 1f,
        faceFill = listOf(1f, 1f, 1f, 0f),
        faceMaxLuma = 1f,
        clampLimit = 1f + 9999f,
        ringShadowOpacity = if (large) 0.1f else if (dark) 0.4f else 0.15f, ringShadowRadius = 3f, ringShadowStroke = 4f,
        ringShadowMask = 0f, ringShadowOffsetY = 8f,
        shadowOpacity = if (large) 0.001f else 0.0018f, shadowRadius = 8f, shadowOffsetY = 7f,
        shadowFaceOpacity = 1f,
        shadowColor = if (large) listOf(0f, 0f, 0f) else shadowColor,
        rimLight = 0f,
        bleedOpacity = 0f, bleedAmount = 0f, bleedHeight = 1f, bleedSpreadDp = 0f,
    )
}

internal fun GlassOptics.Companion.lens(heightDp: Float, style: GlassLensStyle): GlassOptics {
    val large = style == GlassLensStyle.LARGE
    return GlassOptics(
        innerAmount = (if (large) -0.15f else -0.3f) * heightDp,
        innerHeight = maxOf(0.25f, (if (large) 0.1f else 0.18f) * heightDp),
        outerAmount = 0f, outerHeight = 0.25f,
        highlightAngle = 90f,
        highlightHeight = 1f,
        highlightSpread = cos(2.094395f),
        highlightAmount = 1f / 0.5f - 2f,
        highlightOffset = -0.6666667f,
        highlightBias = -0.3f,
    )
}

internal class GlassLensState internal constructor(
    internal val progress: Animatable<Float, AnimationVector1D>,
    internal val width: Animatable<Float, AnimationVector1D>,
    internal val height: Animatable<Float, AnimationVector1D>,
) {
    internal val flex = LensFlex()
    internal fun visibleSize() = Size(width.value * flex.scaleX.floatValue, height.value * flex.scaleY.floatValue)
    internal fun visibleCenter(c: Offset) = Offset(c.x + flex.driftX.floatValue, c.y + flex.driftY.floatValue)
}

internal object GlassLensTrace {
    @Volatile var sink: ((String) -> Unit)? = null
}

internal class LensFlex {
    val scaleX = mutableFloatStateOf(1f)
    val scaleY = mutableFloatStateOf(1f)
    val driftX = mutableFloatStateOf(0f)
    val driftY = mutableFloatStateOf(0f)
    private val integrator = VelocityIntegrator()
    private val vel = DoubleArray(4)
    private var lastNs = Long.MIN_VALUE
    private var lastSample = Double.NEGATIVE_INFINITY

    private companion object {
        const val SAMPLE_INTERVAL = 1.0 / 60.0
    }

    val settled: Boolean get() = scaleX.floatValue == 1f && scaleY.floatValue == 1f && driftX.floatValue == 0f &&
        driftY.floatValue == 0f && vel.all { it == 0.0 }

    fun reset() { integrator.reset(); lastNs = Long.MIN_VALUE; lastSample = Double.NEGATIVE_INFINITY }

    fun update(nanos: Long, p: Offset, w: Float, h: Float) {
        val t = nanos / 1e9
        if (t - lastSample >= SAMPLE_INTERVAL - 0.002) { integrator.add(t, p.x.toDouble(), p.y.toDouble()); lastSample = t }
        val mix = ((minOf(w, h) - 37.0) / (70.0 - 37.0)).coerceIn(0.0, 1.0)
        val norm = lerp(2000.0, 2500.0, mix)
        val pts = lerp(10.0, 100.0, mix)
        val minS = lerp(0.9, 0.75, mix)
        val maxS = lerp(1.1, 1.15, mix)
        val loW = maxOf(minS, 1 - pts / w); val hiW = minOf(1 + pts / w, maxS)
        val loH = maxOf(minS, 1 - pts / h); val hiH = minOf(1 + pts / h, maxS)
        val ax = integrator.ax / norm; val ay = integrator.ay / norm
        var sx = 1.0; var sy = 1.0; var dx = 0.0; var dy = 0.0
        if (ax != 0.0) {
            val s = softClamp(lerp(1.0, hiW, ax), loW, hiW)
            sx += s - 1; dx = (1 - s) * 0.5 * w * (if (integrator.vx < 0) -1.0 else 1.0)
            sy += softClamp(lerp(1.0, loH, ax), loH, hiH) - 1
        }
        if (ay != 0.0) {
            val s = softClamp(lerp(1.0, hiH, ay), loH, hiH)
            sy += s - 1; dy = (1 - s) * 0.5 * h * (if (integrator.vy < 0) -1.0 else 1.0)
            sx += softClamp(lerp(1.0, loW, ay), loW, hiW) - 1
        }
        val zeta = lerp(0.56, 1.0, mix); val response = lerp(0.444, 0.5, mix)
        val k = (2 * PI / response).pow(2); val c = 2 * zeta * kotlin.math.sqrt(k)
        var dt = if (lastNs == Long.MIN_VALUE) 0.0 else (nanos - lastNs) / 1e9
        lastNs = nanos
        val states = arrayOf(scaleX, scaleY, driftX, driftY)
        val goals = doubleArrayOf(sx, sy, dx, dy)
        val pos = DoubleArray(4) { states[it].floatValue.toDouble() }
        while (dt > 0) {
            val step = minOf(dt, 0.001); dt -= step
            for (i in 0..3) { vel[i] += (-k * (pos[i] - goals[i]) - c * vel[i]) * step; pos[i] += vel[i] * step }
        }
        for (i in 0..3) {
            if (kotlin.math.abs(pos[i] - goals[i]) < 1e-4 && kotlin.math.abs(vel[i]) < 1e-3) { pos[i] = goals[i]; vel[i] = 0.0 }
            states[i].floatValue = pos[i].toFloat()
        }
    }

    private fun lerp(a: Double, b: Double, t: Double) = (1 - t) * a + t * b

    private fun softClamp(x: Double, lo: Double, hi: Double): Double {
        val r = (hi - lo) / 3.0
        return when {
            x < lo -> lo + r * kotlin.math.tanh(0.55 * (x - lo) / r)
            x > hi -> hi + r * kotlin.math.tanh(0.55 * (x - hi) / r)
            else -> x
        }
    }
}

internal class VelocityIntegrator {
    private class Sample(val t: Double, val x: Double, val y: Double, val vx: Double, val vy: Double)
    private val samples = ArrayDeque<Sample>()
    private var px = 0.0; private var py = 0.0
    var vx = 0.0; private set
    var vy = 0.0; private set
    var ax = 0.0; private set
    var ay = 0.0; private set

    private var hasV = false
    private var hasA = false

    fun reset() { samples.clear(); vx = 0.0; vy = 0.0; ax = 0.0; ay = 0.0; hasV = false; hasA = false }

    private fun ema(old: Double, new: Double, has: Boolean) = if (has) ALPHA * new + (1 - ALPHA) * old else new

    fun add(t: Double, x: Double, y: Double) {
        val last = samples.lastOrNull()
        if (last != null && t - last.t > HYSTERESIS) reset()
        val prev = samples.lastOrNull()
        if (prev == null) { px = x; py = y; samples.addLast(Sample(t, x, y, 0.0, 0.0)); return }
        if (t <= prev.t) return
        px = ALPHA * x + (1 - ALPHA) * px; py = ALPHA * y + (1 - ALPHA) * py
        vx = ema(vx, (px - prev.x) / (t - prev.t), hasV)
        vy = ema(vy, (py - prev.y) / (t - prev.t), hasV)
        hasV = true
        while (samples.isNotEmpty() && (t - samples.first().t > HYSTERESIS || samples.size >= MAX_SAMPLES)) samples.removeFirst()
        val old = samples.firstOrNull()
        if (old != null && t > old.t) {
            ax = ema(ax, (kotlin.math.abs(vx) - kotlin.math.abs(old.vx)) / (t - old.t), hasA)
            ay = ema(ay, (kotlin.math.abs(vy) - kotlin.math.abs(old.vy)) / (t - old.t), hasA)
            hasA = true
        }
        samples.addLast(Sample(t, px, py, vx, vy))
    }

    private companion object {
        const val ALPHA = 0.3
        const val HYSTERESIS = 0.05
        const val MAX_SAMPLES = 5
    }
}

@Composable
internal fun rememberGlassLens(lifted: Boolean, rest: Size, liftedSize: Size, style: GlassLensStyle, pulse: Int = 0): GlassLensState {
    val state = remember { GlassLensState(Animatable(0f), Animatable(rest.width), Animatable(rest.height)) }
    var seenPulse by remember { mutableIntStateOf(pulse) }
    val pulsed = pulse != seenPulse
    var liftedAt by remember { mutableLongStateOf(Long.MIN_VALUE) }
    SideEffect {
        if ((lifted || pulsed) && liftedAt == Long.MIN_VALUE) liftedAt = System.nanoTime()
        if (pulsed) seenPulse = pulse
    }
    LaunchedEffect(lifted, liftedAt) {
        if (lifted || liftedAt == Long.MIN_VALUE) return@LaunchedEffect
        val wait = LENS_HANG_TIME_NS - (System.nanoTime() - liftedAt)
        if (wait > 0) delay(wait / 1_000_000)
        liftedAt = Long.MIN_VALUE
    }
    val up = lifted || pulsed || liftedAt != Long.MIN_VALUE
    val target = if (up) liftedSize else rest
    LaunchedEffect(up, target) {
        val lifted = up
        val size = if (lifted) iosSpring<Float>(style.liftDamping, style.liftResponse)
            else iosSpring(style.unliftDamping, style.unliftResponse)
        val fade = if (lifted) iosSpring<Float>(style.liftDamping, style.liftResponse)
            else iosSpring(UNLIFT_FADE_DAMPING, UNLIFT_FADE_RESPONSE)
        coroutineScope {
            launch { state.width.animateTo(target.width, size) }
            launch { state.height.animateTo(target.height, size) }
            launch { state.progress.animateTo(if (lifted) 1f else 0f, fade) }
        }
    }
    return state
}

@Composable
internal fun GlassLens(
    state: GlassLensState,
    center: () -> Offset,
    backdrop: GlassBackdrop,
    areaWidth: Dp,
    areaHeight: Dp,
    glassHeightDp: Float,
    style: GlassLensStyle,
    restingColor: Color,
    modifier: Modifier = Modifier,
    dark: Boolean = isBlazeDark(),
    shadowColor: List<Float> = LensShadow.SWITCH_LIGHT,
    restingShadow: Boolean = false,
    showRestingSurface: Boolean = true,
    liftedContent: (DrawScope.() -> Unit)? = null,
    liftedContentVibrant: Pair<Color, Color>? = null,
    fringeAspectSwap: Boolean = false,
) {
    val profile = remember(glassHeightDp, style, dark, shadowColor) { GlassProfile.lens(glassHeightDp, style, dark, shadowColor) }
    val optics = remember(glassHeightDp, style) { GlassOptics.lens(glassHeightDp, style) }
    val a = rememberGraphicsLayer(); val l = rememberGraphicsLayer(); val h = rememberGraphicsLayer(); val f = rememberGraphicsLayer()
    val renderer = remember(a, l, h, f, profile, optics) { GlassRenderer(a, l, h, f, 0, optics, profile = profile) }
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentCenter by rememberUpdatedState(center)
    LaunchedEffect(state) {
        val flex = state.flex
        val pose = { Triple(currentCenter(), state.width.value, state.height.value) }
        while (true) {
            val still = pose()
            if (flex.settled) { snapshotFlow { pose() }.first { it != still }; flex.reset() }
            var quiet = 0
            while (quiet < 3) {
                val before = pose()
                withFrameNanos { now ->
                    val c = currentCenter()
                    flex.update(now, state.visibleCenter(c), state.width.value, state.height.value)
                    quiet = if (pose() == before && flex.settled) quiet + 1 else 0
                    GlassLensTrace.sink?.invoke("$now ${c.x} ${c.y} ${state.width.value} ${state.height.value} " +
                        "${flex.scaleX.floatValue} ${flex.scaleY.floatValue} ${flex.driftX.floatValue}")
                }
            }
        }
    }
    Box(modifier.wrapContentSize(Alignment.TopStart, unbounded = true).size(areaWidth, areaHeight).onGloballyPositioned { own = it }) {
        val fringe = remember(style) { if (style == GlassLensStyle.LARGE) LensForegroundFringe() else null }
        val contentPass = remember { LensContentPass() }
        val rimPass = remember { LensRimPass() }
        val contentLayer = rememberGraphicsLayer()
        val vibrantPasses = remember { List(3) { LensContentPass() } }
        val vibrantLayers = List(3) { rememberGraphicsLayer() }
        Box(Modifier.fillMaxSize().graphicsLayer {
            alpha = state.progress.value
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            val r = lensRect(currentCenter(), state, density)
            val rim = rimPass.effect(r, density, 1f, profile.gradientOvalization)
            renderEffect = if (fringe == null) rim else android.graphics.RenderEffect.createChainEffect(
                rim.asAndroidRenderEffect(), fringe.effect(r, density, glassHeightDp, fringeAspectSwap).asAndroidRenderEffect()).asComposeRenderEffect()
        }.drawBehind {
            if (state.progress.value <= 0f) { renderer.forgetTiles(); return@drawBehind }
            val rect = lensRect(currentCenter(), state, density)
            if (fringe != null) {
                val m = (if (fringeAspectSwap) 8f else 4f) * density
                val under = androidx.compose.ui.graphics.Path().apply {
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(rect.inflate(m), CornerRadius(rect.height / 2f + m)))
                }
                clipPath(under) { drawPageUnder(backdrop, own) }
            }
            drawLens(backdrop, own, renderer, rect)
            val vibrant = liftedContentVibrant
            if (vibrant != null && liftedContent != null) {
                val passes = listOf(
                    Triple(1, vibrant.first, androidx.compose.ui.graphics.BlendMode.Multiply),
                    Triple(1, vibrant.second, androidx.compose.ui.graphics.BlendMode.Plus),
                    Triple(2, Color.Black, androidx.compose.ui.graphics.BlendMode.SrcOver))
                passes.forEachIndexed { i, (mode, tint, blend) ->
                    val layer = vibrantLayers[i]
                    layer.record(androidx.compose.ui.unit.Density(density, fontScale), layoutDirection,
                        IntSize(size.width.toInt(), size.height.toInt())) {
                        drawRect(Color.Transparent, blendMode = androidx.compose.ui.graphics.BlendMode.Src)
                        liftedContent(this)
                    }
                    layer.renderEffect = vibrantPasses[i].effect(rect, density, style, mode, tint)
                    layer.blendMode = blend
                    drawLayer(layer)
                }
                return@drawBehind
            }
            contentLayer.record(androidx.compose.ui.unit.Density(density, fontScale), layoutDirection,
                IntSize(size.width.toInt(), size.height.toInt())) {
                drawRect(Color.Transparent, blendMode = androidx.compose.ui.graphics.BlendMode.Src)
                liftedContent?.invoke(this)
            }
            contentLayer.renderEffect = contentPass.effect(rect, density, style)
            drawLayer(contentLayer)
        })
        Canvas(Modifier.fillMaxSize()) {
            val p = state.progress.value
            if (!showRestingSurface || p >= 1f) return@Canvas
            val r = lensRect(currentCenter(), state, density)
            if (restingShadow) drawIntoCanvas { c ->
                val sigma = RESTING_SHADOW_RADIUS * density
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.TRANSPARENT
                    setShadowLayer((sigma - 0.5f) / 0.57735f, 0f, RESTING_SHADOW_OFFSET_Y * density,
                        android.graphics.Color.argb(RESTING_SHADOW_OPACITY * (1f - p), 0f, 0f, 0f))
                }
                c.nativeCanvas.drawRoundRect(r.left, r.top, r.right, r.bottom, r.height / 2f, r.height / 2f, paint)
            }
            drawRoundRect(restingColor.copy(alpha = restingColor.alpha * (1f - p)), r.topLeft, r.size,
                CornerRadius(r.height / 2f))
        }
    }
}

private fun lensRect(center: Offset, s: GlassLensState, density: Float): Rect {
    val size = s.visibleSize(); val c = s.visibleCenter(center)
    val w = size.width * density; val h = size.height * density
    return Rect(c.x * density - w / 2f, c.y * density - h / 2f, c.x * density + w / 2f, c.y * density + h / 2f)
}

private fun DrawScope.drawPageUnder(backdrop: GlassBackdrop, own: LayoutCoordinates?) {
    val source = backdrop.coordinates ?: return
    val self = own ?: return
    if (!source.isAttached || !self.isAttached || backdrop.size == IntSize.Zero) return
    val origin = source.localPositionOf(self, Offset.Zero)
    translate(-origin.x, -origin.y) { drawLayer(backdrop.layer) }
}

private fun DrawScope.drawLens(backdrop: GlassBackdrop, own: LayoutCoordinates?, renderer: GlassRenderer, rect: Rect) {
    val source = backdrop.coordinates ?: return
    val self = own ?: return
    if (!source.isAttached || !self.isAttached || backdrop.size == IntSize.Zero) return
    val origin = source.localPositionOf(self, Offset.Zero)
    translate(-origin.x, -origin.y) {
        renderer.draw(this, backdrop.layer, rect.translate(origin), rect.height / 2f, rect.height / 2f,
            viewport = Size(backdrop.size.width.toFloat(), backdrop.size.height.toFloat()))
    }
}

private data class LensTouch(val down: Offset, val now: Offset)

private fun Modifier.lensTouch(link: ScrollContainerLink, stillPress: Boolean = false, gestureKey: Any = Unit,
    onEnd: ((LensTouch?) -> Unit)? = null,
    onTouch: (LensTouch?) -> Unit): Modifier =
    scrollContainerLink(link).pointerInput(gestureKey) {
        fun finish(end: LensTouch?) {
            if (onEnd != null) onEnd(end) else onTouch(null)
        }
        awaitEachGesture {
            val d = awaitFirstDown(requireUnconsumed = false)
            val start = d.position / density
            val container = link.container()
            if (container != null) {
                when (val r = awaitContentTouch(d, container)) {
                    ContentTouch.Gone -> return@awaitEachGesture
                    is ContentTouch.Tap -> {
                        val end = LensTouch(start, r.up.position / density)
                        onTouch(LensTouch(start, start)); onTouch(end); finish(end)
                        return@awaitEachGesture
                    }
                    is ContentTouch.Claimed -> {
                        if (r.moved && stillPress) {
                            do {
                                val c = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break
                                c.consume()
                            } while (c.pressed)
                            return@awaitEachGesture
                        }
                        onTouch(LensTouch(start, (r.at ?: d).position / density))
                    }
                }
            } else onTouch(LensTouch(start, start))
            var end: LensTouch? = null
            while (true) {
                val c = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: break
                if (!c.pressed) {
                    if (onEnd != null && c.changedToUp()) end = LensTouch(start, c.position / density)
                    if (container != null) c.consume()
                    break
                }
                if (container != null) c.consume()
                onTouch(LensTouch(start, c.position / density))
            }
            finish(end)
        }
    }

private fun trackOff(dark: Boolean) =
    if (dark) Color(235, 235, 245, 76) else Color(60, 60, 67, 76)
private fun trackOn(dark: Boolean) =
    if (dark) Color(48, 209, 88) else Color(52, 199, 89)
private fun sliderTrack(dark: Boolean) =
    if (dark) Color(1f, 1f, 1f, 0.1f) else Color(0f, 0f, 0f, 0.1f)
private fun sliderFill(dark: Boolean) =
    if (dark) Color(0, 145, 255) else Color(0, 136, 255)
private fun segmentTrack(dark: Boolean) = if (dark) Color(118, 118, 128, 61) else Color(118, 118, 128, 31)
private const val RESTING_SHADOW_OPACITY = 0.14f
private const val RESTING_SHADOW_RADIUS = 5f
private const val RESTING_SHADOW_OFFSET_Y = 1f
private val RESTING_WHITE = Color.White
private fun segmentResting(dark: Boolean) = if (dark) Color(235, 235, 245, 77) else Color.White
internal object IosTextMatch {
    const val SEGMENT_SIZE = 13.45f
    const val SEGMENT_WEIGHT = 425
    const val SEGMENT_WEIGHT_SELECTED = 520
    const val SEGMENT_WEIGHT_DARK = 390
    const val SEGMENT_WEIGHT_SELECTED_DARK = 470
    const val SEGMENT_TRACKING = 0.2f
    const val BODY_SIZE = 17f
    const val BODY_TRACKING = 0.3f
    const val BODY_WEIGHT_DARK = 365
    fun segment(color: Color, selected: Boolean, dark: Boolean = false) = TextStyle(color = color,
        fontSize = SEGMENT_SIZE.sp, textAlign = TextAlign.Center, letterSpacing = SEGMENT_TRACKING.sp,
        fontWeight = FontWeight(when {
            dark && selected -> SEGMENT_WEIGHT_SELECTED_DARK; dark -> SEGMENT_WEIGHT_DARK
            selected -> SEGMENT_WEIGHT_SELECTED; else -> SEGMENT_WEIGHT }))
    fun body(color: Color, dark: Boolean = false) = TextStyle(color = color, fontSize = BODY_SIZE.sp,
        letterSpacing = BODY_TRACKING.sp, fontWeight = if (dark) FontWeight(BODY_WEIGHT_DARK) else FontWeight.Normal)
}

private fun segmentLabel(dark: Boolean) = if (dark) Color.White else Color.Black

@Composable
internal fun GlassSwitchCore(checked: Boolean, onCheckedChange: (Boolean) -> Unit, backdrop: GlassBackdrop, modifier: Modifier = Modifier,
    dark: Boolean = isBlazeDark(), enabled: Boolean = true) {
    var touch by remember { mutableStateOf<LensTouch?>(null) }
    var displayed by remember { mutableStateOf(checked) }
    var zero by remember { mutableFloatStateOf(0f) }
    var flipped by remember { mutableStateOf(false) }
    if (touch == null || !enabled) displayed = checked
    LaunchedEffect(enabled) { if (!enabled) { touch = null; zero = 0f; flipped = false } }
    val travel = touch?.let { it.now.x - it.down.x } ?: 0f
    val pressed = enabled && touch != null
    val target = if (pressed) knobPositionAdjusted(checked, travel) else if (displayed) KNOB_ON_X else KNOB_OFF_X
    val x = rememberSpringFollower(if (checked) KNOB_ON_X else KNOB_OFF_X, target, 1f, 0.3f)
    val y = remember { Animatable(KNOB_Y) }
    LaunchedEffect(pressed) { y.animateTo(if (pressed) KNOB_Y_PRESSED else KNOB_Y, iosSpring(1f, 0.3f)) }
    val well = remember { Animatable(if (checked) 0f else -WELL_TRAVEL) }
    LaunchedEffect(displayed) {
        well.animateTo(if (displayed) 0f else -WELL_TRAVEL, if (displayed) iosSpring(1f, 0.68f) else iosSpring(1f, 0.4f))
    }
    var pulse by remember { mutableIntStateOf(0) }
    val lens = rememberGlassLens(pressed, Size(37f, 24f), Size(58f, 38.333332f), GlassLensStyle.SMALL, pulse)
    val currentChecked by rememberUpdatedState(checked)
    val currentChange by rememberUpdatedState(onCheckedChange)
    val currentEnabled by rememberUpdatedState(enabled)
    val view = androidx.compose.ui.platform.LocalView.current
    val link = rememberScrollContainerLink()
    val stateChangeFeedback = { view.performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 34)
        android.view.HapticFeedbackConstants.TOGGLE_ON
        else android.view.HapticFeedbackConstants.CONTEXT_CLICK) }
    Box(modifier.size(SWITCH_W.dp, SWITCH_H.dp)
        .semantics {
            role = Role.Switch
            toggleableState = ToggleableState(checked)
            if (!enabled) disabled() else onClick {
                if (!currentEnabled) false else { currentChange(!currentChecked); true }
            }
        }
        .then(if (enabled) Modifier.lensTouch(link, stillPress = true, onEnd = { up ->
            if (currentEnabled && up != null && touch != null) {
                if (flipped) { if (displayed != currentChecked) { currentChange(displayed); pulse++ } }
                else { currentChange(!currentChecked); pulse++; stateChangeFeedback() }
            } else {
                displayed = currentChecked
            }
            zero = 0f; flipped = false; touch = null
        }) { t ->
            if (currentEnabled && t != null) {
                if (touch == null) { displayed = currentChecked; zero = 0f; flipped = false }
                val t0 = t.now.x - t.down.x - zero
                val toward = if (displayed) -1f else 1f
                if (t0 * toward > FLIP_TRAVEL) { displayed = !displayed; zero += t0; flipped = true; stateChangeFeedback() }
                touch = t
            }
        } else Modifier)) {
        Box(Modifier.layout { measurable, _ ->
            val pad = PAD.dp.roundToPx(); val w = SWITCH_W.dp.roundToPx(); val h = SWITCH_H.dp.roundToPx()
            val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(w + 2 * pad, h + 2 * pad))
            layout(w, h) { placeable.place(-pad, -pad) }
        }.graphicsLayer { alpha = if (enabled) 1f else 0.5f }.padding(PAD.dp)) {
        val local = rememberGlassBackdrop()
        val warped = rememberGlassBackdrop()
        val warp = remember { LensBackdropWarp() }
        LocalContentBackdrop(backdrop, local, (SWITCH_W + 2 * PAD).dp, (SWITCH_H + 2 * PAD).dp,
            Modifier.offset((-PAD).dp, (-PAD).dp), warped = warped, warp = { d ->
                val s = (lens.width.value - 37f) / (58f - 37f)
                warp.effect(lens.visibleCenter(Offset(x.value + PAD, y.value + PAD)) * d, lens.visibleSize() * d,
                    LensBackdropWarp.amount(s), LensBackdropWarp.blur(s), d)
            }) { d ->
            val r = CornerRadius(SWITCH_H / 2f * d)
            translate(PAD * d, PAD * d) {
                val s = Size(SWITCH_W * d, SWITCH_H * d)
                drawRoundRect(trackOff(dark), size = s, cornerRadius = r)
                val o = well.value
                drawRoundRect(Brush.horizontalGradient(listOf(trackOn(dark), trackOn(dark).copy(alpha = 0f)),
                    startX = (WELL_OPAQUE + o) * d, endX = (WELL_CLEAR + o) * d), size = s, cornerRadius = r)
            }
        }
        GlassLens(lens, { Offset(x.value + PAD, y.value + PAD) }, warped, (SWITCH_W + 2 * PAD).dp,
            (SWITCH_H + 2 * PAD).dp, 38.333332f, GlassLensStyle.SMALL, RESTING_WHITE, Modifier.offset((-PAD).dp, (-PAD).dp), dark,
            if (dark) LensShadow.SWITCH_DARK else LensShadow.SWITCH_LIGHT)
        }
    }
}

internal class SpringFollower internal constructor(initial: Float) {
    internal val state = mutableFloatStateOf(initial)
    val value: Float get() = state.floatValue
}

@Composable
internal fun rememberSpringFollower(initial: Float, target: Float, damping: Float, response: Float): SpringFollower {
    val follower = remember { SpringFollower(initial) }
    val currentTarget by rememberUpdatedState(target)
    val currentDamping by rememberUpdatedState(damping)
    val currentResponse by rememberUpdatedState(response)
    LaunchedEffect(Unit) {
        var v = 0.0
        while (true) {
            if (v == 0.0 && follower.value == currentTarget) snapshotFlow { currentTarget }.first { it != follower.value }
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val k = (2.0 * PI / currentResponse).pow(2); val c = 2.0 * currentDamping * kotlin.math.sqrt(k)
                var dt = (now - last) / 1e9; last = now
                var p = follower.value.toDouble()
                val goal = currentTarget.toDouble()
                while (dt > 0) {
                    val h = minOf(dt, 0.001); dt -= h
                    v += (-k * (p - goal) - c * v) * h; p += v * h
                }
                if (kotlin.math.abs(p - goal) < 0.001 && kotlin.math.abs(v) < 0.01) { follower.state.floatValue = goal.toFloat(); v = 0.0; break }
                follower.state.floatValue = p.toFloat()
            }
        }
    }
    return follower
}

internal class LensForegroundFringe {
    private val shader = RuntimeShader(AGSL)
    fun effect(rect: Rect, density: Float, heightDp: Float, aspectSwap: Boolean = false): androidx.compose.ui.graphics.RenderEffect {
        shader.setFloatUniform("center", rect.center.x, rect.center.y)
        shader.setFloatUniform("halfSize", rect.width / 2f, rect.height / 2f)
        val hDp = if (aspectSwap && density > 0f) rect.height / density else heightDp
        shader.setFloatUniform("amount", 2.315789f / 44f * hDp * density)
        shader.setFloatUniform("angle", cos(-0.2617994f), kotlin.math.sin(-0.2617994f))
        shader.setFloatUniform("edgeStart", -0.2f * hDp * density)
        val aspect = if (aspectSwap && rect.height > 0f) rect.width / rect.height else 1f
        shader.setFloatUniform("aspectScale", aspect, 1f / aspect)
        return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
    companion object {
        private const val AGSL = """
uniform shader content;
uniform float2 center;
uniform float2 halfSize;
uniform float amount;
uniform float2 angle;
uniform float edgeStart;
uniform float2 aspectScale;
float3 probe(float2 p, half4 base) {
    half4 c = content.eval(p);
    return float3(c.rgb) / max(float(c.a), 1e-4);
}
half4 main(float2 p) {
    half4 base = content.eval(p);
    float2 q = p - center;
    float radius = min(halfSize.x, halfSize.y);
    float2 a = abs(q) - (halfSize - float2(radius));
    float2 m = max(a, 0.0);
    float lm = length(m);
    float d = lm + min(max(a.x, a.y), 0.0) - radius;
    if (d >= 0.0 || d <= edgeStart) return base;
    float2 n = lm > 0.0 ? sign(q) * m / lm : (a.x > a.y ? float2(sign(q.x), 0.0) : float2(0.0, sign(q.y)));
    float2 dir = float2(angle.y * n.x + angle.x * n.y, angle.x * n.x - angle.y * n.y) * aspectScale;
    float2 D = amount * dir;
    float3 acc = float3(0.0);
    for (int i = 0; i < 3; i++) {
        float w = 1.0 - float(i) / 3.0;
        float3 c = probe(p + w * D, base);
        acc.r += c.r * w; acc.g += c.g * (1.0 - w);
    }
    for (int i = 0; i < 4; i++) {
        float w = float(i) / 3.0;
        float3 c = probe(p - w * D, base);
        acc.g += c.g * (1.0 - w); acc.b += c.b * w;
    }
    float3 col = acc * float3(0.5, 1.0 / 3.0, 0.5);
    float t = clamp((d - edgeStart) / (0.0 - edgeStart), 0.0, 1.0);
    return half4(mix(float3(base.rgb), col * float(base.a), t), base.a);
}
"""
    }
}

internal object LensShadow {
    val SWITCH_LIGHT = listOf(0.443799f, 0.443799f, 0.456201f)
    val SWITCH_DARK = listOf(0.4125f, 0.4125f, 0.4875f)
    val SLIDER_LIGHT = listOf(0.3375f, 0.4575f, 0.5625f)
    val SLIDER_DARK = listOf(0.3375f, 0.465441f, 0.5625f)

    fun slider(tint: Color): List<Float> = listOf(tint.red, tint.green, tint.blue).map { 0.3375f + 0.225f * it }
}

internal class LensRimPass {
    private val shader = RuntimeShader(AGSL)
    fun effect(rect: Rect, density: Float, gain: Float, ovalization: Float): androidx.compose.ui.graphics.RenderEffect {
        val rim = GlassProfile.Companion.KeyFillHighlight
        shader.setFloatUniform("centerPx", rect.center.x, rect.center.y)
        shader.setFloatUniform("halfSizePx", rect.width / 2f, rect.height / 2f)
        shader.setFloatUniform("cornerRadiiPx", rect.height / 2f, rect.height / 2f)
        shader.setFloatUniform("shapeScale", 1f, 1f)
        shader.setFloatUniform("ovalization", ovalization)
        shader.setFloatUniform("density", density)
        shader.setFloatUniform("rimDir", kotlin.math.sin(rim.KEY_ANGLE), -cos(rim.KEY_ANGLE))
        shader.setFloatUniform("rimKey", rim.HEIGHT, rim.SPREAD_COS, rim.AMOUNT, rim.CURVATURE)
        shader.setFloatUniform("rimDiffuse", rim.DIFFUSE_HEIGHT, rim.DIFFUSE_SPREAD_COS, rim.DIFFUSE_AMOUNT, gain)
        for (row in 0..2) shader.setFloatUniform("rim_cm$row", rim.MATRIX[row * 4], rim.MATRIX[row * 4 + 1],
            rim.MATRIX[row * 4 + 2], rim.MATRIX[row * 4 + 3])
        return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
    companion object {
        private const val AGSL = """
uniform shader content;
uniform float2 centerPx;
uniform float2 halfSizePx;
uniform float2 cornerRadiiPx;
uniform float2 shapeScale;
uniform float ovalization;
uniform float density;
uniform float2 rimDir;
uniform float4 rimKey;
uniform float4 rimDiffuse;
uniform float4 rim_cm0;
uniform float4 rim_cm1;
uniform float4 rim_cm2;
float sat(float x) { return clamp(x, 0.0, 1.0); }
float3 sdfShape(float2 p, float2 shapeCenterPx, float2 shapeHalfPx, float2 shapeRadiiPx) {
    float2 restHalf = shapeHalfPx / shapeScale;
    float2 local = (p - shapeCenterPx) / shapeScale;
    float r = max(local.y < 0.0 ? shapeRadiiPx.x : shapeRadiiPx.y, 0.0001);
    float avgRx = r;
    float avgRy = max(0.5 * (shapeRadiiPx.x + shapeRadiiPx.y), 0.0001);
    float mixX = sat((1.5286649465560913 - restHalf.x / avgRx) * 1.891557216644287);
    float mixY = sat((1.5286649465560913 - restHalf.y / avgRy) * 1.891557216644287);
    float R = r * 1.5286649465560913;
    float rEff = mix(R, r, max(mixX, mixY));
    float2 a = abs(local);
    float2 q14 = a - restHalf + rEff;
    float2 u = max((a - restHalf + R) / R, float2(0.0));
    float len = length(u);
    float umax = max(u.x, u.y);
    float t = umax > 0.0 ? sat(min(u.x, u.y) / umax) : 0.0;
    float poly = (((-0.9260540009 * t + 3.1560099125) * t - 3.6412200928) * t + 1.2680300474) * t + 0.2685309947;
    float sc = len + 1.0 - 1.0 / (1.0 - t * t * sat(len) * poly);
    float circ = length(max(u * 1.5286649465560913 - 0.5286650062, float2(0.0))) * 0.6541655660 + 0.3458344340;
    float mx = mix(sc, circ, mixX);
    float my = mix(sc, circ, mixY);
    float sDir = u.y > u.x ? 1.0 : -1.0;
    float wDir = sat(0.5 - sDir + sDir * t);
    float dist = min(max(q14.x, q14.y), 0.0) + R * (mix(mx, my, wDir) - 1.0);
    float2 gq = max(q14, float2(0.0));
    float2 n = (gq.x + gq.y) > 0.0 ? normalize(gq) : (q14.x > q14.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    n *= sign(local);
    if (ovalization>0.0) {
        float2 oval=float2(local.x,local.y*restHalf.x/restHalf.y);
        float ol=length(oval);
        if (ol>0.0) {
            float2 m=mix(n,oval/ol,ovalization);
            float ml=length(m);
            if (ml>0.0) n=m/ml;
        }
    }
    float2 ns = n / shapeScale;
    float nl = max(length(ns), 0.0001);
    return float3(dist / nl / density, ns / nl);
}
float kfLobe(float D, float h, float shade, float proj, float s, float a, float fw) {
    float m=sat(D/fw+0.5)*shade*sat((h-D)/fw+0.5)*sat((proj-s)/max(1.0-s,0.000001));
    return m/max(1.0+a*(1.0-m),0.000001);
}
float kfPair(float D, float proj, float fw) {
    float t=sat(D/rimKey.x);
    float sharp=kfLobe(D,rimKey.x,mix(t<1.0 ? 1.0 : 0.0,1.0-t,rimKey.w),proj,rimKey.y,rimKey.z,fw);
    float diffuse=kfLobe(D,rimDiffuse.x,1.0-sat(D/rimDiffuse.x),proj,rimDiffuse.y,rimDiffuse.z,fw);
    return sharp+diffuse;
}
float keyFillLight(float d, float2 n, float fw) {
    float nl=max(length(n),0.000001);
    float D=-d/nl;
    if (rimDiffuse.w<=0.0 || D< -5.0) return 0.0;
    float2 u=n/nl;
    fw=max((abs(u.x)+abs(u.y))/density,0.0001);
    float proj=dot(rimDir,u);
    return rimDiffuse.w*(kfPair(D,proj,fw)+kfPair(D,-proj,fw));
}
half4 main(float2 p) {
    half4 c = content.eval(p);
    if (c.a <= 0.0) return c;
    float3 s = sdfShape(p, centerPx, halfSizePx, cornerRadiiPx);
    float fw = 1.0 / density;
    float kf = keyFillLight(s.x, s.yz, fw);
    if (kf <= 0.0) return c;
    float3 rgb = float3(c.rgb) / float(c.a);
    float4 v = float4(rgb, 1.0);
    float3 lit = clamp(float3(dot(v, rim_cm0), dot(v, rim_cm1), dot(v, rim_cm2)), 0.0, 1.0);
    return half4(clamp(c.rgb + half3(kf * (lit - rgb)), 0.0, 1.0), c.a);
}
"""
    }
}

internal class LensContentPass {
    private val shader = RuntimeShader(AGSL)
    fun effect(rect: Rect, density: Float, style: GlassLensStyle, mode: Int = 0, tint: Color = Color.Black):
        androidx.compose.ui.graphics.RenderEffect {
        shader.setFloatUniform("mode", mode.toFloat())
        shader.setFloatUniform("tint", tint.red, tint.green, tint.blue)
        val h = rect.height / density
        val large = style == GlassLensStyle.LARGE
        shader.setFloatUniform("center", rect.center.x, rect.center.y)
        shader.setFloatUniform("halfSize", rect.width / 2f, rect.height / 2f)
        shader.setFloatUniform("density", density)
        shader.setFloatUniform("rim", if (large) -0.2f * h else 0f, if (large) 0.16f * h else 0f)
        shader.setFloatUniform("warp", CONTENT_WARP, CONTENT_WARP_HEIGHT)
        shader.setFloatUniform("innerShadow", INNER_SHADOW_OPACITY, INNER_SHADOW_RADIUS, INNER_SHADOW_OFFSET_Y)
        return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
    companion object {
        const val CONTENT_WARP = -17.5f
        const val CONTENT_WARP_HEIGHT = 11.2f
        const val INNER_SHADOW_OPACITY = 0.06f
        const val INNER_SHADOW_RADIUS = 3f
        const val INNER_SHADOW_OFFSET_Y = 7f
        private const val AGSL = """
uniform shader content;
uniform float2 center;
uniform float2 halfSize;
uniform float density;
uniform float2 rim;
uniform float2 warp;
uniform float3 innerShadow;
uniform float mode;
uniform float3 tint;
float sat(float x) { return clamp(x, 0.0, 1.0); }
float lensCurve(float t) { t = sat(t); return sqrt(sat((2.0 - t) * t)); }
float capsule(float2 p, float ov, out float2 v) {
    float2 q = p - center;
    float radius = min(halfSize.x, halfSize.y);
    float2 a = abs(q) - (halfSize - float2(radius));
    float2 m = max(a, 0.0);
    float lm = length(m);
    float2 n = lm > 0.0 ? sign(q) * m / lm : (a.x > a.y ? float2(sign(q.x), 0.0) : float2(0.0, sign(q.y)));
    float2 e = q / (halfSize * halfSize);
    float le = length(e);
    v = (1.0 - ov) * n + ov * (le > 0.0 ? e / le : float2(0.0));
    float lv = length(v);
    v = lv > 0.0 ? v / lv : float2(0.0);
    return lm + min(max(a.x, a.y), 0.0) - radius;
}
float2 disp(float2 p, float amount, float height, float ov) {
    float2 v;
    float d = capsule(p, ov, v);
    if (d >= 0.0 || height <= 0.0) return float2(0.0);
    float depth = -d / density;
    return v * amount * (1.0 - lensCurve(depth / height)) * sat(0.25 + 0.165 * depth) * density;
}
float phi(float z) { float x = z * 0.70710678; float x2 = x * x;
    float e = sqrt(1.0 - exp(-x2 * (1.2732395 + 0.147 * x2) / (1.0 + 0.147 * x2))); return 0.5 + 0.5 * sign(x) * e; }
float innerShade(float2 u, float2 size) {
    float r = innerShadow.y;
    float cx = phi(u.x / r) - phi((u.x - size.x) / r);
    float cy = phi((u.y - innerShadow.z) / r) - phi((u.y - innerShadow.z - size.y) / r);
    return innerShadow.x * (1.0 - cx * cy);
}
half4 main(float2 p) {
    float2 v;
    if (capsule(p, 0.0, v) >= 0.0) return half4(0.0);
    float2 s1 = p + disp(p, rim.x, rim.y, 0.0);
    float2 s2 = s1 + disp(s1, warp.x, warp.y, 0.5);
    half4 label = content.eval(s2);
    if (mode > 0.5 && mode < 1.5) return half4(half3(tint) * label.a, label.a);
    float2 u = (s1 - center + halfSize) / density;
    half a = half(innerShade(u, 2.0 * halfSize / density));
    if (u.x < 0.0 || u.y < 0.0 || u.x > 2.0 * halfSize.x / density || u.y > 2.0 * halfSize.y / density) a = 0.0;
    if (mode > 1.5) return half4(0.0, 0.0, 0.0, a);
    return half4(label.rgb * (1.0 - a), label.a * (1.0 - a) + a);
}
"""
    }
}

internal class LensBackdropWarp {
    private val shader = RuntimeShader(AGSL)
    fun effect(center: Offset, size: Size, amountPt: Float, blurPt: Float, density: Float): androidx.compose.ui.graphics.RenderEffect {
        shader.setFloatUniform("center", center.x, center.y)
        shader.setFloatUniform("halfSize", size.width / 2f, size.height / 2f)
        shader.setFloatUniform("radius", minOf(size.width, size.height) / 2f)
        shader.setFloatUniform("amount", amountPt)
        shader.setFloatUniform("blur", blurPt)
        shader.setFloatUniform("density", density)
        return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
    companion object {
        fun amount(s: Float, style: GlassLensStyle = GlassLensStyle.SMALL) =
            if (style == GlassLensStyle.LARGE) 9f * s else 50f + (9f - 50f) * s
        fun blur(s: Float, style: GlassLensStyle = GlassLensStyle.SMALL) =
            if (style == GlassLensStyle.LARGE) 0f else maxOf(0f, 6f * (1f - s))
        private const val AGSL = """
uniform shader content;
uniform float2 center;
uniform float2 halfSize;
uniform float radius;
uniform float amount;
uniform float blur;
uniform float density;
float sat(float x) { return clamp(x, 0.0, 1.0); }
float lensCurve(float t) { t = sat(t); return sqrt(sat((2.0 - t) * t)); }
half4 main(float2 p) {
    float2 q = p - center;
    float2 a = abs(q) - (halfSize - float2(radius));
    float2 m = max(a, 0.0);
    float lm = length(m);
    float d = lm + min(max(a.x, a.y), 0.0) - radius;
    if (d >= 0.0) return content.eval(p);
    float2 n = lm > 0.0 ? sign(q) * m / lm : (a.x > a.y ? float2(sign(q.x), 0.0) : float2(0.0, sign(q.y)));
    float2 e = q / (halfSize * halfSize);
    float le = length(e);
    float2 v = 0.5 * n + 0.5 * (le > 0.0 ? e / le : float2(0.0));
    float lv = length(v);
    v = lv > 0.0 ? v / lv : float2(0.0);
    float depth = -d / density;
    float disp = amount * (1.0 - lensCurve(depth / 36.0)) * sat(0.25 + 0.165 * depth);
    float2 s = p + v * disp * density;
    if (blur < 0.05) return content.eval(s);
    float r = blur * density * 0.7;
    half4 c = content.eval(s) * 0.25;
    c += (content.eval(s + float2(r, 0.0)) + content.eval(s - float2(r, 0.0))
        + content.eval(s + float2(0.0, r)) + content.eval(s - float2(0.0, r))) * 0.125;
    c += (content.eval(s + float2(r, r)) + content.eval(s - float2(r, r))
        + content.eval(s + float2(r, -r)) + content.eval(s + float2(-r, r))) * 0.0625;
    return c;
}
"""
    }
}

@Composable
private fun LocalContentBackdrop(page: GlassBackdrop, local: GlassBackdrop, width: Dp, height: Dp, modifier: Modifier,
    warped: GlassBackdrop? = null, warp: ((density: Float) -> androidx.compose.ui.graphics.RenderEffect)? = null,
    content: DrawScope.(density: Float) -> Unit) {
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Canvas(modifier.wrapContentSize(Alignment.TopStart, unbounded = true).size(width, height).onGloballyPositioned {
        own = it; local.coordinates = it; local.size = it.size; warped?.coordinates = it; warped?.size = it.size }) {
        val px = IntSize(size.width.toInt(), size.height.toInt())
        val d = density
        local.layer.record(size = px) {
            val source = page.coordinates; val self = own
            if (source != null && self != null && source.isAttached && self.isAttached) {
                val origin = source.localPositionOf(self, Offset.Zero)
                translate(-origin.x, -origin.y) { drawLayer(page.layer) }
            }
            content(d)
        }
        if (warped != null && warp != null) {
            warped.layer.record(size = px) { drawLayer(local.layer) }
            warped.layer.renderEffect = warp(d)
        }
        clipRect(0f, 0f, 0f, 0f) { drawLayer(local.layer); warped?.let { drawLayer(it.layer) } }
        content(d)
    }
}

internal fun knobPositionAdjusted(on: Boolean, t: Float): Float {
    val raw = (if (on) KNOB_ON_X_PRESSED else KNOB_OFF_X_PRESSED) + t
    val clamped = raw.coerceIn(KNOB_OFF_X_PRESSED, KNOB_ON_X_PRESSED)
    if (raw == clamped) return clamped
    val d = if (raw < KNOB_OFF_X) -RUBBER_BAND else RUBBER_BAND
    return clamped + d * (1f - 1f / ((raw - clamped) / d * RUBBER_BAND_FACTOR + 1f))
}

private const val FLIP_TRAVEL = 25f
private const val RUBBER_BAND = 12f
private const val RUBBER_BAND_FACTOR = 0.55f
private const val SWITCH_W = 63f
private const val SWITCH_H = 28f
private const val KNOB_OFF_X = 20.5f
private const val KNOB_ON_X = 42.5f
private const val KNOB_OFF_X_PRESSED = 20.333334f
private const val KNOB_ON_X_PRESSED = 42.666668f
private const val KNOB_Y = 14f
private const val KNOB_Y_PRESSED = 13.833333f
private const val WELL_TRAVEL = 567f
private const val WELL_OPAQUE = 63f
private const val WELL_CLEAR = 567f
private const val PAD = 40f

internal fun sliderShowsRestingThumb(visibility: BlazeVisibility): Boolean =
    visibility != BlazeVisibility.Hidden

internal fun sliderHitAccepts(start: Offset, knobX: Float, trackWidth: Float, showRestingThumb: Boolean): Boolean {
    if (start.y < 4f - SLIDER_HIT_Y || start.y >= 28f + SLIDER_HIT_Y) return false
    return if (showRestingThumb) {
        start.x >= knobX - 18.5f - SLIDER_HIT_X && start.x < knobX + 18.5f + SLIDER_HIT_X
    } else {
        start.x >= -SLIDER_HIT_X && start.x < trackWidth + SLIDER_HIT_X
    }
}

@Composable
internal fun GlassSliderCore(value: Float, onValueChange: (Float) -> Unit, backdrop: GlassBackdrop, width: Dp, modifier: Modifier = Modifier,
    dark: Boolean = isBlazeDark(), thumbVisibility: BlazeVisibility = BlazeVisibility.Automatic, tint: Color? = null,
    onEditingChanged: ((Boolean) -> Unit)? = null, requireHorizontalIntent: Boolean = false, reversed: Boolean = false,
    enabled: Boolean = true) {
    val axis = SliderAxis(reversed)
    var lifted by remember { mutableStateOf(false) }
    val showRestingThumb = sliderShowsRestingThumb(thumbVisibility)
    val lens = rememberGlassLens(lifted, Size(37f, 24f), Size(37f * 1.55f, 24f * 1.55f), GlassLensStyle.SMALL)
    val w by rememberUpdatedState(width.value)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnEditingChanged by rememberUpdatedState(onEditingChanged)
    val currentRequireHorizontalIntent by rememberUpdatedState(requireHorizontalIntent)
    val currentValue by rememberUpdatedState(value)
    val currentEnabled by rememberUpdatedState(enabled)
    val scope = rememberCoroutineScope()
    var settle by remember { mutableStateOf<Job?>(null) }
    val view = androidx.compose.ui.platform.LocalView.current
    val screenDensity = androidx.compose.ui.platform.LocalDensity.current.density
    val feedbackConductor = remember { SliderEdgeFeedbackConductor() }
    feedbackConductor.epsilon = sliderFeedbackEpsilon(w, screenDensity)
    var over by remember { mutableFloatStateOf(0f) }
    val raw = remember { floatArrayOf(value) }
    var interactive by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) {
        if (!enabled) {
            settle?.cancel()
            over = 0f
        }
    }
    if (!interactive && settle?.isActive != true) {
        feedbackConductor.moveToValue(value, interactive = false)
    }
    fun show(r: Float) {
        if (!currentEnabled) return
        raw[0] = r
        val shown = sliderRubberBand(r, w)
        val clamped = shown.coerceIn(0f, 1f)
        over = shown - clamped
        GlassLensTrace.sink?.invoke("S ${over * w}")
        when (feedbackConductor.moveToValue(r, interactive = true)) {
            SliderEdgeFeedback.MIN -> {
                GlassLensTrace.sink?.invoke("H min")
                sliderEdgeHaptic(view, isMax = false)
            }
            SliderEdgeFeedback.MAX -> {
                GlassLensTrace.sink?.invoke("H max")
                sliderEdgeHaptic(view, isMax = true)
            }
            SliderEdgeFeedback.NONE -> Unit
        }
        currentOnChange(clamped)
    }
    val input = if (!enabled) Modifier else Modifier.pointerInput(showRestingThumb, reversed) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!currentEnabled) return@awaitEachGesture
                val start = down.position / density - Offset(0f, SLIDER_TOUCH_OUT)
                val knobX = axis.physicalLeft(SliderGeometry(currentValue, over, w).knobX, 0f, w)
                if (!sliderHitAccepts(start, knobX, w, showRestingThumb)) return@awaitEachGesture
                val running = settle?.isActive == true
                settle?.cancel()
                if (showRestingThumb) lifted = true
                interactive = true
                val tracker = VelocityTracker()
                tracker.addPosition(down.uptimeMillis, down.position)
                var target = if (running) raw[0] else currentValue
                val entry = when {
                    !currentRequireHorizontalIntent -> SliderDragEntry.Any
                    !running && target == 0f -> SliderDragEntry.Increasing
                    !running && target == 1f -> SliderDragEntry.Decreasing
                    else -> SliderDragEntry.Horizontal
                }
                var dragging = false
                var lastX = 0f
                try {
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!currentEnabled) break
                        tracker.addPosition(c.uptimeMillis, c.position)
                        c.consume()
                        if (!c.pressed) break
                        val p = c.position / density
                        val displacement = p - down.position / density
                        val moved = Offset(axis.logicalDelta(displacement.x), displacement.y)
                        if (!dragging && sliderDragPassesSlop(entry, moved)) {
                            dragging = true
                            currentOnEditingChanged?.invoke(true)
                            val heading = when (entry) {
                                SliderDragEntry.Any -> moved.x / moved.getDistance()
                                SliderDragEntry.Horizontal -> kotlin.math.sign(moved.x)
                                else -> entry.sign
                            }
                            lastX = axis.logicalDelta(down.position.x / density) + heading * SLIDER_PAN_HYSTERESIS
                        }
                        if (dragging) {
                            val x = axis.logicalDelta(p.x)
                            target += (x - lastX) / w
                            lastX = x
                            show(target)
                        }
                    }
                } finally {
                    lifted = false
                    interactive = false
                    if (dragging) currentOnEditingChanged?.invoke(false)
                }
                if (dragging && currentEnabled) {
                    val v = axis.logicalDelta(tracker.calculateVelocity().x) / density / w
                    val from = target
                    var goal = from + v * SLIDER_PROJECTION
                    if (kotlin.math.abs(goal - from) < SLIDER_PROJECTION_MIN / w) goal = currentValue
                    goal = goal.coerceIn(0f, 1f)
                    GlassLensTrace.sink?.invoke("R ${v * w} ${from * w} ${goal * w}")
                    settle = scope.launch { springValue(from, goal, v) { show(it) } }
                }
            }
        }
    Box(modifier.size(width, SLIDER_H.dp)) {
        val center = {
            val knob = axis.physicalLeft(SliderGeometry(value, over, w).knobX, 0f, w)
            Offset(knob + SLIDER_PAD, (if (lifted) 15.5f else 16f) + SLIDER_PAD)
        }
        val local = rememberGlassBackdrop()
        val warped = rememberGlassBackdrop()
        val warp = remember { LensBackdropWarp() }
        val liftedW = 37f * 1.55f
        LocalContentBackdrop(backdrop, local, width + (2 * SLIDER_PAD).dp, (SLIDER_H + 2 * SLIDER_PAD).dp,
            Modifier.offset((-SLIDER_PAD).dp, (-SLIDER_PAD).dp), warped = warped, warp = { d ->
                val s = (lens.width.value - 37f) / (liftedW - 37f)
                warp.effect(lens.visibleCenter(center()) * d, lens.visibleSize() * d,
                    0f, LensBackdropWarp.blur(s), d)
            }) { d ->
            translate(SLIDER_PAD * d, SLIDER_PAD * d) {
                val g = SliderGeometry(value, over, w, thumbless = !showRestingThumb)
                val th = g.trackH * d; val x0 = axis.physicalLeft(g.trackLeft, g.trackW, w) * d; val y = (TRACK_Y + TRACK_H / 2f) * d - th / 2f
                val track = androidx.compose.ui.graphics.Path().apply {
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(x0, y, x0 + g.trackW * d, y + th, CornerRadius(th / 2f)))
                }
                drawPath(track, sliderTrack(dark))
                if (g.fillW > 0f) clipPath(track) {
                    val fillX = axis.physicalLeft(g.trackLeft, g.fillW, w) * d
                    drawRoundRect(tint ?: sliderFill(dark), Offset(fillX, y), Size(g.fillW * d, th), CornerRadius(th / 2f))
                }
            }
        }
        if (showRestingThumb) {
            GlassLens(lens, center, warped,
                width + (2 * SLIDER_PAD).dp, (SLIDER_H + 2 * SLIDER_PAD).dp, 24f * 1.55f, GlassLensStyle.SMALL, RESTING_WHITE,
                Modifier.offset((-SLIDER_PAD).dp, (-SLIDER_PAD).dp), dark, LensShadow.slider(tint ?: sliderFill(dark)),
                restingShadow = true, showRestingSurface = true)
        }
        Box(Modifier.offset(0.dp, (-SLIDER_TOUCH_OUT).dp).size(width, (SLIDER_H + 2 * SLIDER_TOUCH_OUT).dp).then(input))
    }
}

internal class SliderAxis(private val reversed: Boolean) {
    fun physicalLeft(logicalLeft: Float, span: Float, trackWidth: Float): Float =
        if (reversed) trackWidth - logicalLeft - span else logicalLeft

    fun logicalDelta(physicalDelta: Float): Float = if (reversed) -physicalDelta else physicalDelta
}

internal enum class SliderDragEntry(val sign: Float) { Any(0f), Horizontal(0f), Increasing(1f), Decreasing(-1f) }

internal fun sliderDragPassesSlop(entry: SliderDragEntry, travel: Offset): Boolean =
    when (entry) {
        SliderDragEntry.Any -> travel.getDistance()
        SliderDragEntry.Horizontal -> kotlin.math.abs(travel.x)
        else -> travel.x * entry.sign
    } >= SLIDER_PAN_HYSTERESIS - 0.01f

internal fun sliderRubberBand(r: Float, w: Float): Float {
    val c = r.coerceIn(0f, 1f)
    if (r == c) return r
    val rad = SLIDER_STRETCH / w
    val d = kotlin.math.abs(r - c)
    return c + kotlin.math.sign(r - c) * rad * (1f - 1f / (0.55f * d / rad + 1f))
}

internal enum class SliderEdgeFeedback { NONE, MIN, MAX }

internal fun sliderFeedbackEpsilon(trackLengthDp: Float, density: Float): Float {
    if (trackLengthDp <= 0f || density <= 0f) return 0.0001f
    val raw = (1f / density) / trackLengthDp
    return raw.coerceIn(0.0001f, 1f)
}

internal class SliderEdgeFeedbackConductor(var epsilon: Float = 0.0001f) {
    private var currentRegion = REGION_NONE
    private var lastValue = Float.NaN

    fun moveToValue(value: Float, interactive: Boolean): SliderEdgeFeedback {
        if (!lastValue.isNaN() && kotlin.math.abs(value - lastValue) <= epsilon) {
            return SliderEdgeFeedback.NONE
        }
        val newRegion = when {
            value < epsilon -> REGION_MIN
            value <= 1f - epsilon -> REGION_MIDDLE
            else -> REGION_MAX
        }
        val feedback = if (interactive && currentRegion != REGION_NONE && newRegion != REGION_MIDDLE && newRegion != currentRegion) {
            if (newRegion == REGION_MAX) SliderEdgeFeedback.MAX else SliderEdgeFeedback.MIN
        } else {
            SliderEdgeFeedback.NONE
        }
        currentRegion = newRegion
        lastValue = value
        return feedback
    }

    private companion object {
        const val REGION_NONE = 0
        const val REGION_MIN = 1
        const val REGION_MIDDLE = 2
        const val REGION_MAX = 3
    }
}

private fun sliderEdgeHaptic(view: android.view.View, isMax: Boolean) {
    val type = if (android.os.Build.VERSION.SDK_INT >= 34) {
        if (isMax) android.view.HapticFeedbackConstants.SEGMENT_TICK
        else android.view.HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
    } else {
        if (isMax) android.view.HapticFeedbackConstants.CONTEXT_CLICK
        else android.view.HapticFeedbackConstants.CLOCK_TICK
    }
    view.performHapticFeedback(type)
}

internal class SliderGeometry(value: Float, over: Float, w: Float, thumbless: Boolean = false) {
    val trackW: Float
    val trackH: Float
    val trackLeft: Float
    val knobX: Float
    val fillW: Float
    init {
        val o = kotlin.math.abs(over) * w
        trackW = w + (1f - SLIDER_DRIFT) * o
        val f = o / SLIDER_STRETCH
        val baseH = if (thumbless) TRACK_H_THUMBLESS else TRACK_H
        val minT = minOf(baseH * 0.92f, baseH - 4f)
        trackH = baseH * (1f - f) + minT * f
        trackLeft = w / 2f + kotlin.math.sign(over) * (SLIDER_DRIFT + 0.5f) * o - trackW / 2f
        val v = value.coerceIn(0f, 1f)
        val knobLocal = 18.5f + v * (trackW - 37f)
        knobX = trackLeft + knobLocal
        fillW = if (thumbless) {
            v * trackW
        } else {
            val t = (minOf(v, 1f - v) / SLIDER_FILL_BLEND).coerceIn(0f, 1f)
            v * trackW * (1f - t) + knobLocal * t
        }
    }
}

private const val TRACK_H_THUMBLESS = 7f

private const val SLIDER_H = 31f
private const val SLIDER_HIT_X = (48f - 37f) / 2f
private const val SLIDER_HIT_Y = (48f - 24f) / 2f
private const val SLIDER_PAN_HYSTERESIS = 10f
private const val SLIDER_PROJECTION = 0.099f
private const val SLIDER_PROJECTION_MIN = 10f
private const val SLIDER_STRETCH = 12f
private const val SLIDER_DRIFT = 0.27f
private const val SLIDER_FILL_BLEND = 0.02f
private const val SLIDER_PAD = 48f
private const val SLIDER_TOUCH_OUT = 8f

private suspend fun springValue(from: Float, to: Float, v0: Float, onValue: (Float) -> Unit) {
    val k = (2.0 * PI / 0.4).pow(2); val c = 2.0 * 1.0 * kotlin.math.sqrt(k)
    var p = from.toDouble(); var v = v0.toDouble()
    var last = withFrameNanos { it }
    while (true) {
        val now = withFrameNanos { it }
        var dt = (now - last) / 1e9; last = now
        while (dt > 0) { val h = minOf(dt, 0.001); dt -= h; v += (-k * (p - to) - c * v) * h; p += v * h }
        if (kotlin.math.abs(p - to) < 1e-5 && kotlin.math.abs(v) < 1e-4) { onValue(to); return }
        onValue(p.toFloat())
    }
}
private const val TRACK_H = 6f
private const val TRACK_Y = 12.5f

@Composable
internal fun GlassSegmentedControlCore(labels: List<String>, optionKeys: List<*>, selected: Int, onSelect: (Int) -> Unit,
    backdrop: GlassBackdrop, width: Dp, modifier: Modifier = Modifier, dark: Boolean = isBlazeDark(),
    segmentModifier: (Int) -> Modifier = { Modifier }) {
    val generation = remember(optionKeys, width, LocalDensity.current.density) { Any() }
    val activeGeneration by rememberUpdatedState(generation)
    val n = labels.size
    if (n == 0) return
    val seg = width.value / n
    var touch by remember(generation) { mutableStateOf<LensTouch?>(null) }
    var dragging by remember(generation) { mutableStateOf(false) }
    var shown by remember(optionKeys, selected) { mutableIntStateOf(selected.coerceIn(0, n - 1)) }
    var pulse by remember { mutableIntStateOf(0) }
    val restW = seg - 4f; val restH = SEG_H - 4f
    val lens = rememberGlassLens(dragging, Size(restW, restH), Size(restW + 24f, restH + 16f), GlassLensStyle.LARGE, pulse)
    val home = seg * shown + seg / 2f
    val target = touch?.takeIf { dragging }?.let { segmentDragCenter(home + it.now.x - it.down.x, seg / 2f, width.value - seg / 2f) } ?: home
    val cx = rememberSpringFollower(home, target, 0.85f, if (dragging) 0.2f else 0.4f)
    val dispatchTouch by rememberUpdatedState<(LensTouch) -> Unit> { t ->
        if (touch == null) dragging = (t.down.x / seg).toInt().coerceIn(0, n - 1) == shown
        touch = t
    }
    val dispatchEnd by rememberUpdatedState<(LensTouch?) -> Unit> { end ->
        val wasDragging = dragging
        dragging = false
        touch = null
        val inside = end != null && end.now.x in -SEG_MOSTLY_INSIDE..(width.value + SEG_MOSTLY_INSIDE) &&
            end.now.y in -SEG_MOSTLY_INSIDE..(SEG_H + SEG_MOSTLY_INSIDE)
        if (end != null && (wasDragging || inside)) {
            val i = (end.now.x / seg).toInt().coerceIn(0, n - 1)
            if (i != selected) { if (!wasDragging) pulse++; shown = i; onSelect(i) }
        }
    }
    val link = rememberScrollContainerLink()
    Box(modifier.size(width, SEG_H.dp).lensTouch(link, gestureKey = generation, onEnd = { end ->
        if (generation === activeGeneration) dispatchEnd(end)
    }) { t ->
        if (t != null && generation === activeGeneration) dispatchTouch(t)
    }) {
        val local = rememberGlassBackdrop()
        val warped = rememberGlassBackdrop()
        val warp = remember { LensBackdropWarp() }
        val center = { Offset(cx.value + SEG_PAD, SEG_H / 2f + SEG_PAD) }
        LocalContentBackdrop(backdrop, local, width + (2 * SEG_PAD).dp, (SEG_H + 2 * SEG_PAD).dp,
            Modifier.offset((-SEG_PAD).dp, (-SEG_PAD).dp), warped = warped, warp = { d ->
                val s = (lens.width.value - restW) / 24f
                warp.effect(lens.visibleCenter(center()) * d, lens.visibleSize() * d,
                    LensBackdropWarp.amount(s, GlassLensStyle.LARGE), LensBackdropWarp.blur(s, GlassLensStyle.LARGE), d)
            }) { d ->
            translate(SEG_PAD * d, SEG_PAD * d) {
                drawRoundRect(segmentTrack(dark), size = Size(width.value * d, SEG_H * d), cornerRadius = CornerRadius(SEG_H / 2f * d))
            }
        }
        val measurer = rememberTextMeasurer()
        fun labelStyle(i: Int) = IosTextMatch.segment(segmentLabel(dark), i == shown, dark)
        GlassLens(lens, center, warped, width + (2 * SEG_PAD).dp,
            (SEG_H + 2 * SEG_PAD).dp, restH + 16f, GlassLensStyle.LARGE, segmentResting(dark), Modifier.offset((-SEG_PAD).dp, (-SEG_PAD).dp),
            dark, liftedContent = {
                val fixed = androidx.compose.ui.unit.Density(density, fontScale)
                val room = androidx.compose.ui.unit.Constraints(maxWidth = (segmentTextWidth(seg) * density).toInt())
                labels.forEachIndexed { i, label ->
                    val t = measurer.measure(label, labelStyle(i), overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        maxLines = 1, constraints = room, density = fixed)
                    val c = Offset((seg * i + seg / 2f + SEG_PAD) * density, (SEG_H / 2f + SEG_PAD) * density)
                    drawText(t, topLeft = c - Offset(t.size.width / 2f, t.size.height / 2f))
                }
            })
        Row(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val p = lens.progress.value
                if (p > 0f) {
                    val r = lensRect(center(), lens, density).translate(-SEG_PAD * density, -SEG_PAD * density)
                    drawRoundRect(Color.Black.copy(alpha = p), r.topLeft, r.size, CornerRadius(r.height / 2f),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstOut)
                }
            }) {
            labels.forEachIndexed { i, label ->
                Box(Modifier.size(seg.dp, SEG_H.dp).then(segmentModifier(i))
                    .clearAndSetSemantics {
                        contentDescription = label
                        role = Role.RadioButton
                        this.selected = i == selected
                        onClick { onSelect(i); true }
                    },
                    contentAlignment = Alignment.Center) {
                    BasicText(label, Modifier.widthIn(max = segmentTextWidth(seg).dp), style = labelStyle(i), maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
        }
    }
}

internal fun segmentTextWidth(seg: Float): Float = (seg - 8f).coerceAtLeast(0f)

private const val SEG_H = 32f
private const val SEG_MOSTLY_INSIDE = 70f
private const val SEG_PAD = 48f

internal fun segmentDragCenter(x: Float, first: Float, last: Float): Float {
    val clamped = x.coerceIn(first, last)
    if (x == clamped) return x
    val d = if (x < first) -RUBBER_BAND else RUBBER_BAND
    return clamped + d * (1f - 1f / ((x - clamped) / d * RUBBER_BAND_FACTOR + 1f))
}
