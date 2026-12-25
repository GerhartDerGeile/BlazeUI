package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

internal fun Modifier.interactiveGlassEffect(
    glass: Glass,
    shape: Shape,
    enabled: Boolean,
    drawsGlass: () -> Boolean = { true },
    onEngaged: (Boolean) -> Unit = {},
): Modifier = composed {
    val backdrop = requireGlassBackdrop(LocalGlassBackdrop.current)
    val dark = isBlazeDark()
    val density = LocalDensity.current.density
    var size by remember { mutableStateOf(IntSize.Zero) }
    val w = (size.width / density).toDouble().coerceAtLeast(1.0)
    val h = (size.height / density).toDouble().coerceAtLeast(1.0)
    val press = remember(w, h) { GlassPressProfile.forSize(w, h) }
    var ownTouch by remember { mutableStateOf<GlassTouch?>(null) }
    val touch = ownTouch.takeIf { enabled }
    val lifted = touch != null
    val target = touch?.let { press.flexTargetForFinger(w, h, true, it.sx, it.sy, it.sx + it.tx, it.sy + it.ty) }
        ?: GlassFlex.IDENTITY
    val flex = rememberGlassFlex(press, target, tracking = lifted)
    val glow = rememberGlassGlow(press) {
        touch?.let {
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
    val onEngagedNow by rememberUpdatedState(onEngaged)
    LaunchedEffect(flex, glow) {
        snapshotFlow {
            val f = flex.value
            ownTouch != null || glow.value.visible || abs(f.scaleX - 1) > 0.001 || abs(f.scaleY - 1) > 0.001 ||
                abs(f.driftX) > 0.1 || abs(f.driftY) > 0.1
        }.collect { onEngagedNow(it) }
    }
    val labelAlpha = remember { Animatable(1f) }
    LaunchedEffect(lifted) {
        if (lifted) labelAlpha.snapTo(PRESSED_LABEL_ALPHA)
        else labelAlpha.animateTo(1f, tween(LABEL_RELEASE_MS, easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)))
    }
    val short = minOf(w, h).toFloat()
    val inspector = LocalGlassInspector.current
    val material = remember(short, dark, glass.isClear, inspector) { inspector.material(short, interactiveMaterial(short, dark, glass.isClear)) }
    val tint = remember(glass.tintColor, dark) { glass.tintColor?.let { GlassTint.of(it, dark) } }
    val renderer = rememberGlassRenderer(material.first, material.second, inspector?.diagnostic ?: 0, tint)
    val onFlex by rememberUpdatedState(inspector?.onFlex)
    LaunchedEffect(flex) { snapshotFlow { flex.value }.collect { onFlex?.invoke(it) } }
    val onGlow by rememberUpdatedState(inspector?.onGlow)
    LaunchedEffect(glow) { snapshotFlow { glow.value }.collect { onGlow?.invoke(it) } }
    val radiusPx = remember(shape, size) {
        if (size == IntSize.Zero) 0f else (glassOutline(shape.createOutline(
            androidx.compose.ui.geometry.Size(size.width.toFloat(), size.height.toFloat()),
            androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.unit.Density(density))) as? GlassOutline.Rounded)?.top ?: 0f
    }
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var ownAt by remember { mutableStateOf(Rect.Zero) }
    val margin = remember { IntArray(1) }
    val menuButton = LocalMenuButton.current
    val outer = remember { arrayOf(Constraints()) }
    val littleGain = GlassGlowSpec.littleGain(dark, glass.tintColor)
    Modifier
        .excludedFromBackdrop(backdrop)
        .hiddenBehindMenu(menuButton)
        .onGloballyPositioned { size = it.size }
        .glassTouch(enabled) { ownTouch = it }
        .layout { measurable, constraints ->
            outer[0] = constraints
            val p = measurable.measure(Constraints())
            val m = margin[0]
            layout(p.width - 2 * m, p.height - 2 * m) { p.place(-m, -m) }
        }
        .onGloballyPositioned { own = it; ownAt = it.boundsInWindow() }
        .graphicsLayer {
            val g = glow.value; val f = flex.value
            renderEffect = if (!g.visible) null else {
                val m = margin[0].toFloat()
                val rect = glassRect(f, w.toFloat() * density, h.toFloat() * density, m, density)
                glowEffect.effect(g, press, minOf(w, h), rect, radiusPx,
                    rect.left to rect.top, (density * f.scaleX.toFloat()) to (density * f.scaleY.toFloat()),
                    f.scaleX.toFloat() to f.scaleY.toFloat(), littleGain = littleGain)
            }
        }
        .drawBehind {
            ownAt
            if (drawsGlass()) drawGlass(backdrop, own, renderer, flex.value, radiusPx, margin[0].toFloat(),
                w.toFloat() * density, h.toFloat() * density)
        }
        .layout { measurable, _ ->
            val p = measurable.measure(outer[0])
            val m = (maxOf(p.width, p.height) * GLOW_MARGIN).roundToInt()
            margin[0] = m
            layout(p.width + 2 * m, p.height + 2 * m) { p.place(m, m) }
        }
        .clip(shape)
        .graphicsLayer {
            val f = flex.value
            scaleX = f.scaleX.toFloat(); scaleY = f.scaleY.toFloat()
            translationX = f.driftX.toFloat() * density; translationY = f.driftY.toFloat() * density
            alpha = labelAlpha.value
        }
}

internal fun interactiveMaterial(short: Float, dark: Boolean, clear: Boolean): Pair<GlassProfile, GlassOptics> = when {
    clear -> GlassProfile.clear(short) to GlassOptics.clear(short)
    short <= 80f -> GlassProfile.regular(short, button = true, dark = dark) to GlassOptics.regular(short, button = true, dark = dark)
    else -> GlassProfile.surface(short, dark) to GlassOptics.surface(short, dark)
}
