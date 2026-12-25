@file:OptIn(ExperimentalComposeUiApi::class)

package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.modifier.modifierLocalConsumer
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.modifier.modifierLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Identity space for [glassEffectID] and [glassEffectUnion], like SwiftUI's `@Namespace`. Create one with
 * [rememberBlazeNamespace].
 */
@Stable
class BlazeNamespace internal constructor() {
    internal val transitionSources = androidx.compose.runtime.mutableStateMapOf<Any, MatchedTransitionSourceEntry>()

    override fun toString() = "BlazeNamespace@" + Integer.toHexString(System.identityHashCode(this))
}

/** A [BlazeNamespace] that lives as long as this composition, as `@Namespace var namespace` in a SwiftUI view. */
@Composable
fun rememberBlazeNamespace(): BlazeNamespace = remember { BlazeNamespace() }

/**
 * How glass inside a [GlassEffectContainer] appears and disappears, like SwiftUI's `GlassEffectTransition`. Set it with
 * [glassEffectTransition]; without it iOS picks by distance (see [glassEffectTransition]).
 */
@Immutable
class GlassEffectTransition private constructor(private val name: String) {
    override fun toString() = "GlassEffectTransition.$name"

    companion object {
        /**
         * The default. Glass within the container's spacing of other glass flows out of and back into the nearest one:
         * it stays merged with it and shrinks to 0.2 of its size towards that glass's centre. Farther away it
         * materializes like [materialize].
         */
        val matchedGeometry = GlassEffectTransition("matchedGeometry")

        /** The glass becomes a glass of its own, grows to 1.2 of its size about its centre and fades. */
        val materialize = GlassEffectTransition("materialize")

        /** No transition: the glass appears and disappears at once. */
        val identity = GlassEffectTransition("identity")
    }
}

/** Default values of [GlassEffectContainer]. */
object GlassEffectContainerDefaults {
    /** How far glass merges when `spacing` is not given. */
    val Spacing: Dp = 8.dp

    /**
     * Fallback when no [withBlazeAnimation] wraps the change. SwiftUI takes the timing from `withAnimation` around the
     * change; Blaze does the same from [withBlazeAnimation]. Default: `withAnimation(.easeInOut(duration: 0.6))` =
     * cubic Bézier (0.42, 0, 0.58, 1), 0.6 s.
     */
    val Animation: AnimationSpec<Float> = tween(600, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f))
}

/**
 * Glass that lies close together flows together, like SwiftUI's `GlassEffectContainer(spacing:content)`: every
 * [glassEffect] inside is drawn as one glass, joined by the iOS smooth union wherever two shapes come closer than about
 * [spacing]. Moving glass (animate its offset or size as usual in Compose) morphs the bridge every frame, as SwiftUI
 * does under `withAnimation`.
 *
 * Glass that enters or leaves the composition inside the container appears and disappears with its
 * [glassEffectTransition] over [animation]; [glassEffectID] names it and [glassEffectUnion] draws several pieces as one
 * shape. The content is laid out like a [Box].
 *
 * Glass that leaves while other glass enters close by becomes that glass (circle -> capsule). Interactive glass
 * ([Glass.interactive]) takes part in all of this; under a finger it draws itself, with its touch reaction.
 */
@Composable
fun GlassEffectContainer(
    modifier: Modifier = Modifier,
    spacing: Dp? = null,
    animation: AnimationSpec<Float> = GlassEffectContainerDefaults.Animation,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = requireGlassBackdrop(LocalGlassBackdrop.current)
    val scope = rememberCoroutineScope()
    val graphics = LocalGraphicsContext.current
    val state = remember { GlassContainerState(scope, graphics) }
    state.spacingDp = (spacing ?: GlassEffectContainerDefaults.Spacing).value
    state.animation = animation
    state.dark = isBlazeDark()
    state.inspector = LocalGlassInspector.current
    state.layoutDirection = LocalLayoutDirection.current
    state.densityScope = LocalDensity.current
    LaunchedEffect(state) { withFrameNanos { }; state.started = true }
    DisposableEffect(state) { onDispose { state.dispose() } }
    Box(modifier.onGloballyPositioned { state.placed(it.positionInParent()) }) {
        Box(Modifier.matchParentSize().excludedFromBackdrop(backdrop)
            .onGloballyPositioned { state.box = it }
            .drawBehind { state.drawGlass(this, backdrop) })
        androidx.compose.runtime.CompositionLocalProvider(LocalGlassEffectContainer provides state) { content() }
        Box(Modifier.matchParentSize().excludedFromBackdrop(backdrop).drawBehind { state.drawLeaving(this) })
    }
}

/**
 * Names this glass within [namespace], like SwiftUI's `.glassEffectID(_:in)`. Write it after the glass, as in SwiftUI:
 * `Modifier.glassEffect.glassEffectID("1", namespace)`. Only glass inside a [GlassEffectContainer] uses it. Glass that
 * leaves and glass that enters with the same ID in one change morph into each other, however far apart.
 */
fun Modifier.glassEffectID(id: Any?, namespace: BlazeNamespace): Modifier =
    modifierLocalConsumer { ModifierLocalGlassElement.current?.let { it.id = id; it.idNamespace = namespace } }

/**
 * Draws all glass with the same [id] in [namespace] as one shape, like SwiftUI's `.glassEffectUnion(id:namespace)`: the
 * frames of the pieces are joined into one rectangle and the first piece's shape is drawn in it, however far apart they
 * are. Note: Compose's `CircleShape` on a wide frame is a capsule, SwiftUI's `Circle` a circle in the middle. Write it
 * after the glass: `Modifier.glassEffect.glassEffectUnion("tools", namespace)`.
 */
fun Modifier.glassEffectUnion(id: Any?, namespace: BlazeNamespace): Modifier =
    modifierLocalConsumer { ModifierLocalGlassElement.current?.let { it.union = id; it.unionNamespace = namespace } }

/**
 * How this glass appears and disappears inside a [GlassEffectContainer], like SwiftUI's `.glassEffectTransition(_)`.
 * Without it the glass behaves as with [GlassEffectTransition.matchedGeometry]: within the container's spacing of other
 * glass it flows into it, farther away it materializes.
 */
fun Modifier.glassEffectTransition(transition: GlassEffectTransition): Modifier =
    modifierLocalConsumer { ModifierLocalGlassElement.current?.transition = transition }

internal val LocalGlassEffectContainer = staticCompositionLocalOf<GlassContainerState?> { null }

private val ModifierLocalGlassElement = modifierLocalOf<GlassEffectElement?> { null }

internal fun Modifier.containedGlassEffect(container: GlassContainerState, glass: Glass, shape: Shape): Modifier = composed {
    val backdrop = requireGlassBackdrop(LocalGlassBackdrop.current)
    val element = remember(container) { GlassEffectElement(container, inserted = container.started) }
    element.glass = glass
    element.shape = shape
    DisposableEffect(element) {
        container.add(element)
        onDispose { container.remove(element) }
    }
    Modifier
        .excludedFromBackdrop(backdrop)
        .onGloballyPositioned { element.coordinates = it; element.at = it.boundsInWindow() }
        .drawWithContent { element.drawContent(this) }
        .modifierLocalProvider(ModifierLocalGlassElement) { element }
}

internal fun Modifier.containedInteractiveGlassEffect(container: GlassContainerState, glass: Glass, shape: Shape,
    enabled: Boolean): Modifier = composed {
    val element = remember(container) { GlassEffectElement(container, inserted = container.started) }
    element.glass = glass
    element.shape = shape
    DisposableEffect(element) {
        container.add(element)
        onDispose { container.remove(element) }
    }
    Modifier
        .onGloballyPositioned { element.coordinates = it; element.at = it.boundsInWindow() }
        .modifierLocalProvider(ModifierLocalGlassElement) { element }
        .interactiveGlassEffect(glass, shape, enabled, drawsGlass = { element.drawsItself() },
            onEngaged = { element.engaged = it })
        .drawWithContent { element.drawContent(this) }
}

internal fun resolveAppearAnimation(
    containerDefault: AnimationSpec<Float>,
    pending: GlassTransaction.Pending?,
): AnimationSpec<Float> = when {
    pending == null -> containerDefault
    pending.animation == null -> snap()
    else -> pending.animation.spec()
}

internal enum class GlassTransitionKind {
    Matched, Materialize, Identity,
    Morph,
    Replaced,
}

internal class GlassEffectElement(val container: GlassContainerState, inserted: Boolean) {
    var glass by mutableStateOf(Glass.regular)
    var shape by mutableStateOf<Shape>(BlazeCapsuleShape)
    var id: Any? by mutableStateOf(null)
    var idNamespace: BlazeNamespace? = null
    var union: Any? by mutableStateOf(null)
    var unionNamespace: BlazeNamespace? = null
    var transition: GlassEffectTransition? by mutableStateOf(null)
    var moving by mutableStateOf(inserted)
    var engaged by mutableStateOf(false)
    fun drawsItself() = engaged && !moving
    var coordinates: LayoutCoordinates? = null
    var at by mutableStateOf(Rect.Zero)
    var home = Rect.Zero
    val progress = Animatable(if (inserted) 1f else 0f)
    var leaving by mutableStateOf(false)
    var kind: GlassTransitionKind? = null
    var partner: GlassEffectElement? = null
    var anchor: Rect? = null
    var content: GraphicsLayer? = null

    fun frameAt(p: Float): Pair<Rect, Float> = when (if (p <= 0f && kind != GlassTransitionKind.Morph) null else kind) {
        GlassTransitionKind.Morph -> {
            val from = partner?.home ?: home
            val start = if (home.width * home.height >= from.width * from.height) from
                else Rect(from.center - Offset(home.width / 2, home.height / 2), home.size)
            val frame = Rect(home.left + (start.left - home.left) * p, home.top + (start.top - home.top) * p,
                home.right + (start.right - home.right) * p, home.bottom + (start.bottom - home.bottom) * p)
            frame to 1f - 0.8f * p.coerceIn(0f, 1f)
        }
        GlassTransitionKind.Replaced -> (partner?.frameAt(partner?.progress?.value ?: 0f)?.first ?: home) to
            1f - 0.8f * p.coerceIn(0f, 1f)
        GlassTransitionKind.Matched -> {
            val s = 1f - 0.8f * p
            val c = home.center + (matchedTarget() - home.center) * p
            Rect(c.x - home.width * s / 2, c.y - home.height * s / 2, c.x + home.width * s / 2, c.y + home.height * s / 2) to s
        }
        GlassTransitionKind.Materialize -> {
            val s = 1f + 0.2f * p
            val c = home.center
            Rect(c.x - home.width * s / 2, c.y - home.height * s / 2, c.x + home.width * s / 2, c.y + home.height * s / 2) to s
        }
        else -> home to 1f
    }

    private fun matchedTarget(): Offset {
        val to = anchor ?: partner?.home ?: return home.center
        return nearestRoundEnd(to, home.center)
    }

    fun shownProgress(): Float {
        val p = progress.value
        return if (kind == GlassTransitionKind.Identity) (if (leaving) 1f else 0f) else p
    }

    fun styleContent(layer: GraphicsLayer, density: Float) {
        val p = shownProgress()
        if (p <= 0f || home.isEmpty) {
            layer.alpha = 1f; layer.scaleX = 1f; layer.scaleY = 1f; layer.translationX = 0f; layer.translationY = 0f
            layer.renderEffect = null
            return
        }
        val (frame, s) = frameAt(p)
        layer.pivotOffset = Offset.Zero
        layer.scaleX = s; layer.scaleY = s
        val morph = kind == GlassTransitionKind.Morph || kind == GlassTransitionKind.Replaced
        val centred = morph && frame.width < home.width * s
        layer.translationX = if (centred) frame.center.x - home.left - home.width * s / 2
            else frame.left - home.left + if (morph) home.width * (1 - s) / 2 else 0f
        layer.translationY = frame.top - home.top + if (morph) home.height * (1 - s) / 2 else 0f
        layer.alpha = 1f - p.coerceIn(0f, 1f)
        val blur = 10f * p.coerceIn(0f, 1f) * density
        layer.renderEffect = if (blur > 0.01f) BlurEffect(blur, blur, TileMode.Decal) else null
    }

    fun drawContent(scope: androidx.compose.ui.graphics.drawscope.ContentDrawScope) = with(scope) {
        val layer = content ?: container.graphics.createGraphicsLayer().also { content = it }
        layer.record { this@with.drawContent() }
        container.resolve(this@GlassEffectElement)
        styleContent(layer, density)
        drawLayer(layer)
    }

    fun release() {
        content?.let { container.graphics.releaseGraphicsLayer(it) }
        content = null
    }
}

internal class GlassContainerState(val scope: CoroutineScope, val graphics: GraphicsContext) {
    var spacingDp = GlassEffectContainerDefaults.Spacing.value
    var animation: AnimationSpec<Float> = GlassEffectContainerDefaults.Animation
    var dark = false
    var inspector: GlassInspector? = null
    var layoutDirection = LayoutDirection.Ltr
    var densityScope: androidx.compose.ui.unit.Density = androidx.compose.ui.unit.Density(1f)
    var started = false
    private var disposed = false
    val elements = mutableStateListOf<GlassEffectElement>()
    var box: LayoutCoordinates? = null
    private val glassPath = Path()
    private var placedAt: Offset? = null

    fun placed(at: Offset) {
        placedAt?.let { keepLeaving(at - it) }
        placedAt = at
    }

    fun keepLeaving(moved: Offset) {
        if (moved != Offset.Zero) for (e in elements) if (e.leaving) e.home = e.home.translate(-moved)
    }
    private val renderers = HashMap<Any, GroupRenderer>()

    fun add(element: GlassEffectElement) {
        elements += element
        val pending = GlassTransaction.pending
        if (element.progress.value > 0f) scope.launch {
            try {
                element.progress.animateTo(0f, resolveAppearAnimation(animation, pending))
            } finally {
                if (!element.leaving) { element.kind = null; element.moving = false }
            }
        }
    }

    fun remove(element: GlassEffectElement) {
        if (disposed || !started) { elements -= element; element.release(); return }
        if (element.transition == GlassEffectTransition.identity) { elements -= element; element.release(); return }
        element.leaving = true
        element.moving = true
        element.kind = null
        val pending = GlassTransaction.pending
        scope.launch {
            try {
                element.progress.animateTo(1f, resolveAppearAnimation(animation, pending))
            } finally {
                elements -= element
                element.release()
            }
        }
    }

    fun dispose() {
        disposed = true
        renderers.values.forEach { it.release(graphics) }
        renderers.clear()
    }

    fun pairMorphs() {
        fun free(e: GlassEffectElement) = e.kind == null && !e.home.isEmpty &&
            (e.transition == null || e.transition == GlassEffectTransition.matchedGeometry)
        val old = elements.filter { it.leaving && free(it) }
        val new = elements.filter { !it.leaving && it.progress.value >= 1f && free(it) }
        if (old.isEmpty() || new.isEmpty()) return
        val reach = spacingDp * densityScope.density
        fun sameId(a: GlassEffectElement, b: GlassEffectElement) = a.id != null && a.id == b.id && a.idNamespace == b.idNamespace
        fun distance(a: Rect, b: Rect) = hypot(max(0f, max(a.left - b.right, b.left - a.right)), max(0f, max(a.top - b.bottom, b.top - a.bottom)))
        fun overlap(a: Rect, b: Rect) = max(0f, min(a.right, b.right) - max(a.left, b.left)) * max(0f, min(a.bottom, b.bottom) - max(a.top, b.top))
        val candidates = old.flatMap { o -> new.map { n -> o to n } }
            .filter { (o, n) -> sameId(o, n) || distance(o.home, n.home) <= reach }
            .sortedWith(compareByDescending<Pair<GlassEffectElement, GlassEffectElement>> { (o, n) -> sameId(o, n) }
                .thenByDescending { (o, n) -> overlap(o.home, n.home).roundToInt() }
                .thenBy { (o, n) -> distance(o.home, n.home) }
                .thenBy { (o, _) -> o.home.top + o.home.left })
        for ((o, n) in candidates) {
            if (o.kind != null || n.kind != null) continue
            o.kind = GlassTransitionKind.Replaced; o.partner = n
            n.kind = GlassTransitionKind.Morph; n.partner = o
        }
    }

    fun resolve(element: GlassEffectElement) {
        if (element.kind != null || element.progress.value <= 0f && !element.leaving) return
        if (element.home.isEmpty) return
        val others = elements.filter { it !== element && !it.leaving && !it.home.isEmpty }
        val density = densityScope.density
        val nearest = others.minByOrNull { shapeGap(element, it) }
        val gapDp = nearest?.let { shapeGap(element, it) / density }
        val requested = element.transition
        element.kind = when {
            requested == GlassEffectTransition.identity -> GlassTransitionKind.Identity
            nearest == null -> GlassTransitionKind.Materialize
            requested == GlassEffectTransition.materialize -> GlassTransitionKind.Materialize
            gapDp != null && gapDp <= spacingDp + 0.001f -> GlassTransitionKind.Matched
            else -> GlassTransitionKind.Materialize
        }
        element.partner = nearest
        element.anchor = nearest?.takeIf { !element.leaving && it.progress.value <= 0f }?.home
    }

    private fun shapeGap(a: GlassEffectElement, b: GlassEffectElement): Float {
        val ra = radiusOf(a); val rb = radiusOf(b)
        var best = Float.MAX_VALUE
        val n = 72
        for (i in 0 until n) {
            val t = (2.0 * Math.PI * i / n)
            val p = pointOnRoundedRect(a.home, ra, cos(t).toFloat(), sin(t).toFloat())
            best = min(best, roundedRectDistance(p, b.home, rb))
        }
        return max(0f, best)
    }

    private fun radiusOf(e: GlassEffectElement): Float = when (val o = outlineOf(e, e.home.size)) {
        is GlassOutline.Rounded -> o.top
        else -> 0f
    }

    private fun outlineOf(e: GlassEffectElement, size: Size): GlassOutline? =
        if (size.width <= 0f || size.height <= 0f) null
        else glassOutline(e.shape.createOutline(size, layoutDirection, densityScope))

    fun drawGlass(scope: DrawScope, backdrop: GlassBackdrop): Unit = with(scope) {
        val box = box ?: return
        val source = backdrop.coordinates ?: return
        if (!box.isAttached || !source.isAttached || backdrop.size == IntSize.Zero) return
        for (e in elements) { e.at; e.progress.value; e.glass; e.shape; e.union; e.transition }
        for (e in elements) if (!e.leaving) {
            val c = e.coordinates
            if (c != null && c.isAttached) e.home = Rect(box.localPositionOf(c, Offset.Zero), c.size.toSize())
        }
        pairMorphs()
        for (e in elements) resolve(e)
        val origin = source.localPositionOf(box, Offset.Zero)
        val viewport = Size(backdrop.size.width.toFloat(), backdrop.size.height.toFloat())
        val used = HashSet<Any>()

        class Piece(val rect: Rect, val outline: GlassOutline, val alpha: Float, val element: GlassEffectElement, val free: Boolean)
        val merged = LinkedHashMap<Glass, MutableList<Piece>>()
        val alone = ArrayList<Piece>()
        val unions = LinkedHashMap<Pair<Any?, BlazeNamespace?>, MutableList<GlassEffectElement>>()
        for (e in elements) {
            if (e.home.isEmpty || e.kind == GlassTransitionKind.Replaced) continue
            if (e.drawsItself()) continue
            val p = e.shownProgress()
            if (e.union != null && e.unionNamespace != null && (p <= 0f || e.kind == GlassTransitionKind.Matched)) {
                unions.getOrPut(e.union to e.unionNamespace) { ArrayList() } += e
                continue
            }
            val (frame, atScale) = e.frameAt(p)
            val morph = e.kind == GlassTransitionKind.Morph
            val s = if (morph) 1f else atScale
            val outline = outlineOf(e, if (morph) frame.size else e.home.size) ?: continue
            val scaled = when (outline) {
                is GlassOutline.Rounded -> GlassOutline.Rounded(outline.top * s, outline.bottom * s)
                is GlassOutline.Free -> outline
            }
            val free = outline is GlassOutline.Free
            if (p > 0f && e.kind == GlassTransitionKind.Materialize || free) {
                alone += Piece(if (free) e.home else frame, scaled, if (e.kind == GlassTransitionKind.Materialize) 1f - p else 1f, e, free)
            } else merged.getOrPut(e.glass.still()) { ArrayList() } += Piece(frame, scaled, 1f, e, false)
        }
        for ((_, members) in unions) {
            val frames = members.map { it.frameAt(it.shownProgress()).first }
            val joined = frames.reduce { a, b -> Rect(min(a.left, b.left), min(a.top, b.top), max(a.right, b.right), max(a.bottom, b.bottom)) }
            val first = members.first()
            val outline = outlineOf(first, joined.size) ?: continue
            if (outline is GlassOutline.Free) alone += Piece(joined, outline, 1f, first, true)
            else merged.getOrPut(first.glass.still()) { ArrayList() } += Piece(joined, outline, 1f, first, false)
        }

        val groups = LinkedHashMap<Glass, MutableList<Piece>>()
        val byBase = LinkedHashMap<Glass, MutableList<Pair<Glass, MutableList<Piece>>>>()
        for ((glass, pieces) in merged) byBase.getOrPut(glass.tint(null)) { ArrayList() } += glass to pieces
        for ((base, kinds) in byBase) {
            val colors = kinds.mapNotNull { it.first.tintColor }.distinct()
            if (colors.size <= 1) groups.getOrPut(base.tint(colors.firstOrNull())) { ArrayList() }.addAll(kinds.flatMap { it.second })
            else for ((glass, pieces) in kinds) groups.getOrPut(glass) { ArrayList() }.addAll(pieces)
        }
        glassPath.rewind()
        for (piece in groups.values.flatten() + alone) {
            val o = piece.outline as? GlassOutline.Rounded ?: continue
            glassPath.addRoundRect(RoundRect(piece.rect.left, piece.rect.top, piece.rect.right, piece.rect.bottom,
                topLeftCornerRadius = CornerRadius(o.top), topRightCornerRadius = CornerRadius(o.top),
                bottomRightCornerRadius = CornerRadius(o.bottom), bottomLeftCornerRadius = CornerRadius(o.bottom)))
        }
        translate(-origin.x, -origin.y) {
            for ((glass, pieces) in groups) {
                pieces.chunked(MAX_MORE_SHAPES + 2).forEachIndexed { chunk, list ->
                    val rounded = list.map { it.outline as GlassOutline.Rounded }
                    val first = list.first()
                    val short = min(first.element.home.width, first.element.home.height) / density
                    val key = Triple("merged", glass, chunk)
                    used += key
                    val r = renderer(key, glass, short, free = false, interactive = list.any { it.element.glass.isInteractive })
                    val rects = list.map { it.rect.translate(origin) }
                    val tinted = list.map { it.element.glass.tintColor != null }
                    val tintShape = if (tinted.all { it } || tinted.none { it }) 0
                        else (if (tinted[0]) 1 else 0) + (if (tinted.getOrElse(1) { false }) 2 else 0)
                    r.renderer.draw(this, backdrop.layer, rects[0], rounded[0].top, rounded[0].bottom, viewport = viewport,
                        union = if (list.size > 1) GlassShapeUnion(rects[1], rounded[1].top, rounded[1].bottom, smoothnessDp = spacingDp,
                            tintShape = tintShape) else null,
                        more = (2 until list.size).map { GlassShapeUnion(rects[it], rounded[it].top, rounded[it].bottom,
                            smoothnessDp = spacingDp, tinted = tinted[it]) })
                }
            }
            for (piece in alone) {
                if (piece.alpha <= 0.001f) continue
                val e = piece.element
                val short = when (val o = piece.outline) {
                    is GlassOutline.Free -> min(o.bounds.width, o.bounds.height) / density
                    else -> min(e.home.width, e.home.height) / density
                }
                val key = Pair("alone", e)
                used += key
                val r = renderer(key, e.glass, short, free = piece.free, interactive = e.glass.isInteractive)
                val paint = if (piece.alpha < 0.999f) Paint().apply { alpha = piece.alpha } else null
                if (paint != null) drawContext.canvas.saveLayer(Rect(Offset.Zero, viewport), paint)
                when (val o = piece.outline) {
                    is GlassOutline.Rounded -> r.renderer.draw(this, backdrop.layer, piece.rect.translate(origin), o.top, o.bottom, viewport = viewport)
                    is GlassOutline.Free -> {
                        val field = r.field(o)
                        r.renderer.draw(this, backdrop.layer, field.bounds.translate(piece.rect.topLeft + origin), 0f, 0f,
                            viewport = viewport, field = field)
                    }
                }
                if (paint != null) drawContext.canvas.restore()
            }
        }
        val stale = renderers.keys.filter { it !in used }
        for (k in stale) renderers.remove(k)?.release(graphics)
    }

    fun drawLeaving(scope: DrawScope): Unit = with(scope) {
        val box = box ?: return
        if (!box.isAttached) return
        for (e in elements) {
            e.progress.value
            if (!e.leaving) continue
            val layer = e.content ?: continue
            e.styleContent(layer, density)
            val draw = { translate(e.home.left, e.home.top) { drawLayer(layer) } }
            if (e.kind == GlassTransitionKind.Replaced) clipPath(glassPath) { draw() } else draw()
        }
    }

    private class GroupRenderer(val layers: List<GraphicsLayer>, val renderer: GlassRenderer, var material: Any?) {
        private var fieldFor: GlassOutline.Free? = null
        private var cached: GlassPathField? = null
        fun field(o: GlassOutline.Free): GlassPathField {
            if (fieldFor !== o || cached == null) { cached = GlassPathField.of(o.path, 4f + 64f); fieldFor = o }
            return cached!!
        }
        fun release(graphics: GraphicsContext) = layers.forEach { graphics.releaseGraphicsLayer(it) }
    }

    private fun renderer(key: Any, glass: Glass, short: Float, free: Boolean, interactive: Boolean): GroupRenderer {
        val material = inspector.material(short, if (interactive && !free) interactiveMaterial(short, dark, glass.isClear)
            else staticMaterial(short, dark, glass.isClear, free))
        val existing = renderers[key]
        if (existing != null) {
            if (existing.material != material) { existing.renderer.setMaterial(material.first, material.second, tiles = true); existing.material = material }
            return existing
        }
        val layers = List(4) { graphics.createGraphicsLayer() }
        val tint = glass.tintColor?.let { GlassTint.of(it, dark) }
        val r = GlassRenderer(layers[0], layers[1], layers[2], layers[3], inspector?.diagnostic ?: 0, material.second,
            profile = material.first, tint = tint)
        return GroupRenderer(layers, r, material).also { renderers[key] = it }
    }
}

internal fun nearestRoundEnd(shape: Rect, point: Offset): Offset {
    val cap = min(shape.width, shape.height) / 2
    fun end(at: Float, low: Float, high: Float) = if (abs(at - low) <= abs(at - high)) low else high
    return Offset(end(point.x, shape.left + cap, shape.right - cap), end(point.y, shape.top + cap, shape.bottom - cap))
}

private fun IntSize.toSize() = Size(width.toFloat(), height.toFloat())

private fun pointOnRoundedRect(r: Rect, radius: Float, dx: Float, dy: Float): Offset {
    var lo = 0f; var hi = r.width + r.height
    repeat(24) {
        val mid = (lo + hi) / 2
        if (roundedRectDistance(Offset(r.center.x + dx * mid, r.center.y + dy * mid), r, radius) < 0f) lo = mid else hi = mid
    }
    return Offset(r.center.x + dx * lo, r.center.y + dy * lo)
}

private fun roundedRectDistance(p: Offset, r: Rect, radius: Float): Float {
    val rr = min(radius, min(r.width, r.height) / 2)
    val qx = abs(p.x - r.center.x) - (r.width / 2 - rr)
    val qy = abs(p.y - r.center.y) - (r.height / 2 - rr)
    return hypot(max(qx, 0f), max(qy, 0f)) + min(max(qx, qy), 0f) - rr
}
