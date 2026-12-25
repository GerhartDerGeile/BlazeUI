package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize

/**
 * The glass of [glassEffect] and [BlazeButton], like SwiftUI's `Glass`: [regular], [clear], or [identity], optionally
 * coloured with [tint] and reacting to touch with [interactive].
 */
@Immutable
class Glass private constructor(
    /** Colour the glass is tinted with, as SwiftUI's `.tint(_)`; `null` untinted. */
    val tintColor: Color?,
    /** `true` for [clear]. */
    val isClear: Boolean = false,
    /** `true` after [interactive]: the glass lifts, stretches and lights up under the finger. */
    val isInteractive: Boolean = false,
    /** `true` for [identity]: no glass effect is drawn; the view renders untouched. */
    val isIdentity: Boolean = false,
) {
    internal fun still(): Glass = if (!isInteractive) this else Glass(tintColor, isClear, false, isIdentity)

    /**
     * The same glass tinted with [color], as `Glass.tint(_)` ([GlassTint]). A gray (no chroma) stays untinted
     * ([GlassTint.of]). On [clear] the tint layer is the one read on regular glass..0 runtime,
     * `Glass.identity.tint(.red)` keeps variant `identity`).
     */
    fun tint(color: Color?): Glass = Glass(color, isClear, isInteractive, isIdentity)

    /**
     * The same glass reacting to touch, as SwiftUI's `Glass.interactive(_)`: while a finger is down it lifts, follows
     * the finger's drag with a stretch and lights up under it, with the iOS springs ([GlassPressProfile]), and the
     * content on it dims to 0.75. It only watches the finger; taps stay with the element (e.g. `Modifier.clickable`).
     * `interactive(false)` turns it off again. On [identity], [isIdentity] is kept.
     */
    fun interactive(isEnabled: Boolean = true): Glass = Glass(tintColor, isClear, isEnabled, isIdentity)

    override fun equals(other: Any?) =
        other is Glass && other.tintColor == tintColor && other.isClear == isClear &&
            other.isInteractive == isInteractive && other.isIdentity == isIdentity
    override fun hashCode() =
        ((31 * tintColor.hashCode() + isClear.hashCode()) * 31 + isInteractive.hashCode()) * 31 + isIdentity.hashCode()
    override fun toString(): String {
        val kind = when {
            isIdentity -> "identity"
            isClear -> "clear"
            else -> "regular"
        }
        return "Glass($kind, tint=$tintColor" + (if (isInteractive) ", interactive" else "") + ")"
    }

    companion object {
        /** The iOS standard glass, `Glass.regular`. */
        val regular = Glass(null)

        /**
         * The iOS highly transparent glass, `Glass.clear`: no blur, no frost, no shadows, stronger refraction, the same
         * in light and dark ([GlassProfile.clear]). As on iOS, what lies behind stays fully visible; iOS advises a
         * dimming layer below when text on it has to stay legible.
         */
        val clear = Glass(null, isClear = true)

        /** Inside a [GlassEffectContainer] it contributes no glass shape. */
        val identity = Glass(null, isIdentity = true)
    }
}

/** A capsule: semicircles on the shorter side, SwiftUI's `Capsule` and the default shape of [glassEffect]. */
val BlazeCapsuleShape: Shape = RoundedCornerShape(50)

/**
 * Draws glass behind this element, in [shape], like SwiftUI's `.glassEffect(_:in)`. The size is this element's
 * layout size; the backdrop comes from the enclosing [BlazeUI] host and the appearance from [isBlazeDark].
 *
 * Modifier order is Compose's: what comes after this modifier lies on the glass, so SwiftUI's
 * `.padding(20).frame(width: 312).glassEffect(...)` reads `Modifier.width(312.dp).glassEffect(...).padding(20.dp)`.
 *
 * Shapes: any Compose [Shape]. Rectangles and rounded rectangles with the same radius left and right (top and bottom
 * may differ), such as [BlazeCapsuleShape], `CircleShape` on a square, `RoundedCornerShape(28.dp)` or `RectangleShape`,
 * are drawn by the renderer's formula with the iOS continuous corners. Every other outline (a `GenericShape`, a path,
 * corners that differ left and right) is drawn from its distance field ([GlassPathField]), as iOS draws a SwiftUI path
 * shape; its glass values then follow the shorter side of the outline's exact bounds.
 *
 * [Glass.interactive] glass reacts to the finger like a glass button (lift, stretch, glow, content at 0.75), as
 * SwiftUI's `.glassEffect(.regular.interactive, in: shape)`; a tap still needs `Modifier.clickable` (with `indication =
 * null`, the glass is the feedback) after this modifier. Its glass values are those iOS uses on such buttons
 * ([interactiveMaterial]). [enabled] `false` is SwiftUI's `.disabled(true)` on the element: the glass keeps its look
 * but stays still under the finger; the label's dimming is the app's, e.g. with [BlazeButtonDefaults.contentColor].
 *
 * Inside a [GlassEffectContainer] the container draws this glass together with the other glass there, merged where they
 * come close, and [glassEffectID], [glassEffectUnion] and [glassEffectTransition] after this modifier apply.
 * Interactive glass there appears, disappears and morphs like any other; under a finger it draws itself.
 */
fun Modifier.glassEffect(glass: Glass = Glass.regular, shape: Shape = BlazeCapsuleShape, enabled: Boolean = true): Modifier {
    if (glass.isIdentity) return this
    return composed {
        val container = LocalGlassEffectContainer.current
        val (placed, effective) = followContainer(shape)
        val moves = glass.isInteractive && movesWhenInteractive(effective)
        val base = placed.glassAnimatedPlacement().menuButtonGlass(glass, effective, moves)
        when {
            LocalMenuLabelCopy.current && glass.tintColor == null -> base
            moves -> {
                if (container != null) base.containedInteractiveGlassEffect(container, glass, effective, enabled)
                else base.interactiveGlassEffect(glass, effective, enabled)
            }
            container != null -> base.containedGlassEffect(container, glass, effective)
            else -> base.staticGlassEffect(glass, effective)
        }
    }
}

@androidx.compose.runtime.Composable
private fun Modifier.menuButtonGlass(glass: Glass, shape: Shape, interactive: Boolean): Modifier {
    val button = LocalMenuButton.current ?: return this
    val dark = isBlazeDark()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    androidx.compose.runtime.DisposableEffect(button) { onDispose { button.glass = null } }
    return onSizeChanged { size ->
        val outline = glassOutline(shape.createOutline(Size(size.width.toFloat(), size.height.toFloat()), direction, density))
        val short = minOf(size.width, size.height) / density.density
        button.glass = if (outline !is GlassOutline.Rounded || short <= 0f) null else {
            val (profile, optics) = if (interactive) interactiveMaterial(short, dark, glass.isClear) else staticMaterial(short, dark, glass.isClear, false)
            GlassMenuButtonGlass(profile, optics, (outline.top / density.density).toDouble()).let { { it } }
        }
    }
}

@androidx.compose.runtime.Composable
private fun followContainer(shape: Shape): Pair<Modifier, Shape> {
    val concentric = (shape as? BlazeConcentricRectangle)?.takeIf { it.followsContainer } ?: return Modifier to shape
    val container = LocalBlazeContainerShape.current
    val view = androidx.compose.ui.platform.LocalView.current
    val density = LocalDensity.current
    val displayRadii = readDisplayCornerRadiiPx(view, density, LocalDisplayCornerRadius.current)
    var insets by remember { mutableStateOf<BlazeContainerEdgeInsets?>(null) }
    val report = Modifier.onGloballyPositioned { c ->
        if (!c.isAttached) return@onGloballyPositioned
        val root = c.findRootCoordinates()
        val own = Rect(root.localPositionOf(c, Offset.Zero), Size(c.size.width.toFloat(), c.size.height.toFloat()))
        val box = container?.boundsInRoot?.takeIf { !it.isEmpty }
            ?: Rect(Offset.Zero, Size(root.size.width.toFloat(), root.size.height.toFloat()))
        val now = computeEdgeInsetsPx(box, own)
        if (now != insets) insets = now
    }
    val radii = container?.cornerRadiiPx?.takeIf { container.boundsInRoot != Rect.Zero } ?: displayRadii
    val resolved = remember(concentric, radii, insets) { insets?.let { concentric.resolved(radii, it) } ?: concentric }
    return report to resolved
}

internal fun movesWhenInteractive(shape: Shape): Boolean {
    val probe = shape.createOutline(Size(160f, 64f), androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.unit.Density(1f))
    return when (val o = glassOutline(probe)) { is GlassOutline.Rounded -> o.top == o.bottom; is GlassOutline.Free -> false }
}

internal fun staticMaterial(short: Float, dark: Boolean, clear: Boolean, free: Boolean): Pair<GlassProfile, GlassOptics> {
    val m = when {
        clear -> GlassProfile.clear(short) to GlassOptics.clear(short)
        !free && short <= 80f -> GlassProfile.regular(short, dark = dark) to GlassOptics.regular(short, dark = dark)
        else -> GlassProfile.surface(short, dark) to GlassOptics.surface(short, dark)
    }
    return if (free) m.first.copy(gradientOvalization = 0f) to m.second else m
}

private fun Modifier.staticGlassEffect(glass: Glass, shape: Shape): Modifier = composed {
    val backdrop = requireGlassBackdrop(LocalGlassBackdrop.current)
    val dark = isBlazeDark()
    val densityScope = LocalDensity.current
    val density = densityScope.density
    val layoutDirection = LocalLayoutDirection.current
    val menuButton = LocalMenuButton.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var at by remember { mutableStateOf(Rect.Zero) }
    val outline = remember(shape, size, layoutDirection, densityScope) {
        if (size == IntSize.Zero) null else glassOutline(shape.createOutline(
            Size(size.width.toFloat(), size.height.toFloat()), layoutDirection, densityScope))
    }
    val free = outline as? GlassOutline.Free
    val short = when {
        free != null -> minOf(free.bounds.width, free.bounds.height) / density
        size == IntSize.Zero -> 64f
        else -> minOf(size.width, size.height) / density
    }
    val inspector = LocalGlassInspector.current
    val material = remember(short, dark, glass.isClear, free != null, inspector) {
        inspector.material(short, staticMaterial(short, dark, glass.isClear, free != null))
    }
    val tint = remember(glass.tintColor, dark) { glass.tintColor?.let { GlassTint.of(it, dark) } }
    val renderer = rememberGlassRenderer(material.first, material.second, inspector?.diagnostic ?: 0, tint)
    val p = material.first
    val marginPx = (if (p.shadowOpacity > 0f) (p.shadowOffsetY + 3f * p.shadowRadius + 1f) * density else 1f + density) + 4f
    val field = remember(free, marginPx) { free?.let { GlassPathField.of(it.path, marginPx) } }
    Modifier
        .excludedFromBackdrop(backdrop)
        .hiddenBehindMenu(menuButton)
        .onGloballyPositioned { own = it; size = it.size; at = it.boundsInWindow() }
        .drawBehind {
            at
            when (val o = outline) {
                null -> Unit
                is GlassOutline.Rounded -> drawGlassEffect(backdrop, own, renderer, Rect(Offset.Zero, this.size), o.top, o.bottom, null)
                is GlassOutline.Free -> drawGlassEffect(backdrop, own, renderer, field!!.bounds, 0f, 0f, field)
            }
        }
}

internal sealed interface GlassOutline {
    data class Rounded(val top: Float, val bottom: Float) : GlassOutline
    class Free(val path: Path, val bounds: Rect) : GlassOutline
}

internal fun glassOutline(outline: Outline): GlassOutline = when (outline) {
    is Outline.Rectangle -> GlassOutline.Rounded(0f, 0f)
    is Outline.Rounded -> {
        val r = outline.roundRect
        val limit = minOf(r.width, r.height) / 2f
        if (r.topLeftCornerRadius == r.topRightCornerRadius && r.bottomLeftCornerRadius == r.bottomRightCornerRadius &&
            r.topLeftCornerRadius.x == r.topLeftCornerRadius.y && r.bottomLeftCornerRadius.x == r.bottomLeftCornerRadius.y)
            GlassOutline.Rounded(minOf(r.topLeftCornerRadius.x, limit), minOf(r.bottomLeftCornerRadius.x, limit))
        else free(Path().apply { addRoundRect(r) })
    }
    is Outline.Generic -> free(outline.path)
}

private fun free(path: Path): GlassOutline.Free {
    val polygons = GlassPathField.flatten(path)
    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
    for (poly in polygons) for (k in poly.indices step 2) {
        minX = minOf(minX, poly[k]); maxX = maxOf(maxX, poly[k]); minY = minOf(minY, poly[k + 1]); maxY = maxOf(maxY, poly[k + 1])
    }
    require(polygons.isNotEmpty()) { "glassEffect: empty outline" }
    return GlassOutline.Free(path, Rect(minX, minY, maxX, maxY))
}

private fun DrawScope.drawGlassEffect(
    backdrop: GlassBackdrop, own: LayoutCoordinates?, renderer: GlassRenderer, local: Rect, topRadiusPx: Float,
    bottomRadiusPx: Float, field: GlassPathField?,
) {
    val source = backdrop.coordinates ?: return
    val self = own ?: return
    if (!source.isAttached || !self.isAttached || backdrop.size == IntSize.Zero || size.minDimension <= 0f) return
    val origin = source.localPositionOf(self, Offset.Zero)
    val rect = local.translate(origin)
    translate(-origin.x, -origin.y) {
        renderer.draw(this, backdrop.layer, rect, topRadiusPx, bottomRadiusPx,
            viewport = Size(backdrop.size.width.toFloat(), backdrop.size.height.toFloat()), field = field)
    }
}
