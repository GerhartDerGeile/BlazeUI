package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import kotlin.math.hypot

/**
 * What glass sees behind it. The app marks one background with [glassBackdropSource];
 * every [BlazeButton] given this state refracts that background.
 */
@Stable
class GlassBackdrop internal constructor(
    internal val layer: GraphicsLayer,
    internal val recordingHost: GlassBackdrop? = null,
) {
    internal var coordinates: LayoutCoordinates? by mutableStateOf(null)
    internal var size by mutableStateOf(IntSize.Zero)
    internal var recording = false
    internal var drawingContent = false
    internal val hosted = HostedGlass()
    internal var behind: GlassBackdrop? = null
    internal val behindUsers = androidx.compose.runtime.mutableIntStateOf(0)
    internal var recordingBehind = false
    internal val bottomBars = androidx.compose.runtime.mutableStateListOf<GlassBackdrop>()
    internal val bufferedStacks = androidx.compose.runtime.mutableStateListOf<LayoutCoordinates>()
    internal var presents: () -> Boolean = { false }
    internal val repeatsPageBuffer: Boolean get() {
        val host = coordinates?.takeIf { it.isAttached } ?: return false
        return !presents() && bufferedStacks.any {
            it.isAttached && it.size == host.size && it.positionInWindow() == host.positionInWindow()
        }
    }
}

@Composable
fun rememberGlassBackdrop(): GlassBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) {
        layer.compositingStrategy = CompositingStrategy.Offscreen
        GlassBackdrop(layer)
    }
}

@Composable
internal fun rememberUnbufferedBackdrop(): GlassBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }
}

/**
 * Records this element's drawing as the background seen through glass. The glass tiles reference this layer, so new
 * background content shows without re-recording them.
 */
fun Modifier.glassBackdropSource(backdrop: GlassBackdrop): Modifier = this
    .marksGlassHost(backdrop)
    .onGloballyPositioned { backdrop.coordinates = it; backdrop.size = it.size }
    .drawWithContent {
        backdrop.recording = true
        try { recordContent(backdrop.layer) } finally { backdrop.recording = false }
        drawLayer(backdrop.layer)
        drawHiddenGlass(backdrop)
    }

internal fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.recordContent(layer: GraphicsLayer) {
    val scope = this
    val d = androidx.compose.ui.unit.Density(density, fontScale)
    layer.record(d, layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
        scope.draw(d, layoutDirection, drawContext.canvas, this.size, drawContext.graphicsLayer) { scope.drawContent() }
    }
}

@Composable
internal fun GlassButtonSurface(
    onClick: () -> Unit,
    backdrop: GlassBackdrop = requireGlassBackdrop(LocalGlassBackdrop.current),
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = height / 2,
    role: Role = Role.Button,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    dark: Boolean = isBlazeDark(),
    tint: Color? = null,
    contentColor: Color? = null,
    profile: GlassProfile = GlassProfile.regular(height.value, button = true, dark = dark),
    optics: GlassOptics = GlassOptics.regular(height.value, button = true, dark = dark),
    diagnostic: Int = 0,
    onFlex: ((GlassFlex) -> Unit)? = null,
    onGlow: ((GlassGlow) -> Unit)? = null,
    flexOverride: (() -> GlassFlex)? = null,
    externalTouch: GlassFinger? = null,
    handlesClick: Boolean = true,
    glassLayer: androidx.compose.ui.graphics.layer.GraphicsLayer? = null,
    content: @Composable () -> Unit,
) {
    val w = width.value.toDouble(); val h = height.value.toDouble()
    val press = remember(w, h) { GlassPressProfile.forSize(w, h) }
    var ownTouch by remember { mutableStateOf<GlassTouch?>(null) }
    val outside = externalTouch?.let { GlassTouch((it.now.x - it.down.x).toDouble(), (it.now.y - it.down.y).toDouble(),
        it.down.x.toDouble(), it.down.y.toDouble()) }
    val touch = outside ?: ownTouch
    val interactive = enabled || externalTouch != null
    val lifted = touch != null && interactive
    val target = touch?.let { press.flexTargetForFinger(w, h, lifted, it.sx, it.sy, it.sx + it.tx, it.sy + it.ty) }
        ?: GlassFlex.IDENTITY
    val ownFlex = rememberGlassFlex(press, target, tracking = lifted)
    val currentFlexOverride by rememberUpdatedState(flexOverride)
    val flex = remember(ownFlex) { object { val value: GlassFlex get() = currentFlexOverride?.invoke() ?: ownFlex.value } }
    val glow = rememberGlassGlow(press) {
        touch?.takeIf { interactive }?.let {
            if (it.tx == 0.0 && it.ty == 0.0) (it.sx to it.sy) to 0.0
            else {
                val f = press.flexTargetForFinger(w, h, true, it.sx, it.sy, it.sx + it.tx, it.sy + it.ty)
                val x = w / 2 + (it.sx + it.tx - w / 2 - f.driftX) / f.scaleX
                val y = h / 2 + (it.sy + it.ty - h / 2 - f.driftY) / f.scaleY
                (x.coerceIn(0.0, w) to y.coerceIn(0.0, h)) to hypot(x - it.sx, y - it.sy)
            }
        }
    }

    val glowEffect = remember { GlassGlowEffect() }
    val labelAlpha = remember { Animatable(1f) }
    LaunchedEffect(lifted) {
        if (lifted) labelAlpha.snapTo(PRESSED_LABEL_ALPHA)
        else labelAlpha.animateTo(1f, tween(LABEL_RELEASE_MS, easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)))
    }
    val currentOnGlow by rememberUpdatedState(onGlow)
    LaunchedEffect(glow) { snapshotFlow { glow.value }.collect { currentOnGlow?.invoke(it) } }
    val currentOnFlex by rememberUpdatedState(onFlex)
    LaunchedEffect(flex) { snapshotFlow { flex.value }.collect { currentOnFlex?.invoke(it) } }
    val glassTint = remember(tint, dark) { tint?.let { GlassTint.of(it, dark) } }
    val renderer = rememberGlassRenderer(profile, optics, diagnostic, glassTint)
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var ownAt by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val margin = maxOf(width, height) * GLOW_MARGIN
    Box(
        Modifier.excludedFromBackdrop(backdrop).then(modifier)
            .size(width, height)
            .then(if (enabled || handlesClick) Modifier.glassTouch(enabled) { ownTouch = it } else Modifier)
            .then(if (handlesClick) Modifier.clickable(interactionSource = interactionSource, indication = null,
                enabled = enabled, role = role, onClick = presentationAction(onClick)) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .requiredSize(width + margin * 2, height + margin * 2)
                .onGloballyPositioned { own = it; ownAt = it.boundsInWindow() }
                .graphicsLayer {
                    val g = glow.value; val f = flex.value
                    renderEffect = if (!g.visible) null else {
                        val m = margin.toPx()
                        val rect = glassRect(f, width.toPx(), height.toPx(), m, density)
                        glowEffect.effect(g, press, minOf(w, h), rect, cornerRadius.toPx(),
                            rect.left to rect.top, (density * f.scaleX.toFloat()) to (density * f.scaleY.toFloat()),
                            f.scaleX.toFloat() to f.scaleY.toFloat(), littleGain = GlassGlowSpec.littleGain(dark, tint))
                    }
                }
                .drawBehind {
                    ownAt
                    val shared = glassLayer
                    if (shared == null) drawGlass(backdrop, own, renderer, flex.value, cornerRadius.toPx(), margin.toPx(), width.toPx(), height.toPx())
                    else {
                        shared.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
                        shared.record(androidx.compose.ui.unit.Density(density, fontScale), layoutDirection,
                            IntSize(size.width.toInt(), size.height.toInt())) {
                            drawGlass(backdrop, own, renderer, flex.value, cornerRadius.toPx(), margin.toPx(), width.toPx(), height.toPx())
                        }
                        drawLayer(shared)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(width, height).clip(RoundedCornerShape(cornerRadius)), contentAlignment = Alignment.Center) {
                Box(Modifier.graphicsLayer {
                    val f = flex.value
                    scaleX = f.scaleX.toFloat(); scaleY = f.scaleY.toFloat()
                    translationX = f.driftX.toFloat() * density; translationY = f.driftY.toFloat() * density
                    alpha = labelAlpha.value
                }) {
                    val ink = contentColor ?: if (dark) Color.White else Color.Black
                    CompositionLocalProvider(LocalBlazeContentColor provides ink.copy(alpha = if (enabled) 1f else disabledLabelAlpha(dark)),
                        LocalGlassLineLimit provides 1) { content() }
                }
            }
        }
    }
}

@androidx.compose.runtime.Immutable
internal data class GlassFinger(val down: Offset, val now: Offset)

internal data class GlassTouch(val tx: Double, val ty: Double, val sx: Double, val sy: Double)

internal const val PRESSED_LABEL_ALPHA = 0.75f
internal const val LABEL_RELEASE_MS = 475

internal const val GLOW_MARGIN = 0.25f

internal fun Modifier.glassTouch(enabled: Boolean, onTouch: (GlassTouch?) -> Unit): Modifier =
    pointerInput(enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val start = down.position
            val d = density
            fun report(p: Offset) {
                val t = p - start
                onTouch(GlassTouch((t.x / d).toDouble(), (t.y / d).toDouble(),
                    (start.x / d).toDouble(), (start.y / d).toDouble()))
            }
            try {
                report(start)
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    report(change.position)
                }
            } finally {
                onTouch(null)
            }
        }
    }

@Composable
internal fun rememberGlassRenderer(profile: GlassProfile, optics: GlassOptics, diagnostic: Int, tint: GlassTint?): GlassRenderer {
    val lowOnly = profile.readsLowLevelOnly && diagnostic == 0
    val a = rememberGraphicsLayer(); val l = rememberGraphicsLayer()
    if (lowOnly) {
        return remember(a, l, profile, optics, diagnostic, tint) {
            GlassRenderer(a, l, diagnostic, optics, profile = profile, tint = tint)
        }
    }
    val h = rememberGraphicsLayer(); val f = rememberGraphicsLayer()
    return remember(a, l, h, f, profile, optics, diagnostic, tint) {
        GlassRenderer(a, l, h, f, diagnostic, optics, profile = profile, tint = tint)
    }
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGlass(
    backdrop: GlassBackdrop, own: LayoutCoordinates?, renderer: GlassRenderer,
    flex: GlassFlex, radiusPx: Float, insetPx: Float, widthPx: Float, heightPx: Float,
) {
    val source = backdrop.coordinates ?: return
    val self = own ?: return
    if (!source.isAttached || !self.isAttached || backdrop.size == IntSize.Zero) return
    val origin = source.localPositionOf(self, Offset.Zero)
    val rect = glassRect(flex, widthPx, heightPx, insetPx, density).translate(origin)
    translate(-origin.x, -origin.y) {
        renderer.draw(this, backdrop.layer, rect, radiusPx, radiusPx,
            viewport = androidx.compose.ui.geometry.Size(backdrop.size.width.toFloat(), backdrop.size.height.toFloat()),
            shapeScaleX = flex.scaleX.toFloat(), shapeScaleY = flex.scaleY.toFloat())
    }
}

internal fun glassRect(flex: GlassFlex, widthPx: Float, heightPx: Float, insetPx: Float, density: Float): Rect {
    val sx = flex.scaleX.toFloat(); val sy = flex.scaleY.toFloat()
    val cx = insetPx + widthPx / 2f + flex.driftX.toFloat() * density
    val cy = insetPx + heightPx / 2f + flex.driftY.toFloat() * density
    return Rect(cx - widthPx * sx / 2f, cy - heightPx * sy / 2f, cx + widthPx * sx / 2f, cy + heightPx * sy / 2f)
}

internal fun disabledLabelAlpha(dark: Boolean): Float = if (dark) 0.504f else 0.711f
