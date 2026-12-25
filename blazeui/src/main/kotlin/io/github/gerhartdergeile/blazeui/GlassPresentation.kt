package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize

/** Marks the element a menu or popover belongs to; hidden while its menu stands in for it. */
@Stable
class BlazeAnchor {
    internal var coordinates: LayoutCoordinates? by mutableStateOf(null)
    internal var hidden by mutableStateOf(false)
    internal var onHeldFinger: ((Offset, Boolean) -> Unit)? = null
    internal var lift: () -> Float = { 1f }
    internal var glass: (() -> GlassMenuButtonGlass)? = null
    internal var surface: ((Rect) -> Rect)? = null
    internal var resting by mutableStateOf<Offset?>(null)

    internal fun boundsIn(space: LayoutCoordinates?): Rect? {
        val own = coordinates ?: return null
        if (space == null || !own.isAttached || !space.isAttached) return null
        return Rect(space.localPositionOf(own, Offset.Zero), Size(own.size.width.toFloat(), own.size.height.toFloat())).let { surface?.invoke(it) ?: it }
    }
}

internal class GlassMenuButtonGlass(val profile: GlassProfile, val optics: GlassOptics, val radius: Double)

internal val LocalMenuButton = staticCompositionLocalOf<BlazeAnchor?> { null }

internal val LocalMenuLabelCopy = staticCompositionLocalOf { false }

internal fun Modifier.hiddenBehindMenu(button: BlazeAnchor?): Modifier =
    if (button == null) this else drawWithContent { if (!button.hidden) drawContent() }

@Composable
fun rememberBlazeAnchor(): BlazeAnchor = remember { BlazeAnchor() }

fun Modifier.blazeAnchor(anchor: BlazeAnchor): Modifier = this
    .onGloballyPositioned { anchor.coordinates = it }
    .graphicsLayer { alpha = if (anchor.hidden) 0f else 1f }

internal fun Modifier.glassAnchorBounds(anchor: BlazeAnchor): Modifier = onGloballyPositioned { anchor.coordinates = it }

@Stable
internal class GlassPresentationHost(internal val backdrop: GlassBackdrop? = null) {
    internal var topPull by mutableStateOf<ControlCenterState?>(null)
    internal var islandPull by mutableStateOf<SigiIslandState?>(null)
    val entries = mutableStateListOf<GlassHostedPresentation>()
    val topBlockingIndex: Int get() = entries.indexOfLast { it.blocksBackground }

    internal fun canPull(state: ControlCenterState): Boolean = topPull === state && !state.shown && topBlockingIndex < 0

    internal fun canPull(state: SigiIslandState): Boolean = islandPull === state && !state.shown && topBlockingIndex < 0

    fun add(entry: GlassHostedPresentation) { if (entry !in entries) entries += entry }
    fun remove(entry: GlassHostedPresentation) { entries -= entry }

    private val tintDimSources = mutableStateListOf<() -> Float>()
    internal val isTintDimmed: Boolean get() = tintDimSources.isNotEmpty()
    internal fun addTintDimmer(source: () -> Float) { if (source !in tintDimSources) tintDimSources += source }
    internal fun removeTintDimmer(source: () -> Float) { tintDimSources -= source }
    private val sheetOccluders = mutableStateListOf<Any>()
    internal val isSheetOccluded: Boolean get() = sheetOccluders.isNotEmpty()
    internal fun addSheetOccluder(token: Any) { if (token !in sheetOccluders) sheetOccluders += token }
    internal fun removeSheetOccluder(token: Any) { sheetOccluders -= token }

    private val presenting = mutableStateListOf<Any>()
    internal val isPresenting: Boolean get() = presenting.isNotEmpty()
    internal fun addPresenting(token: Any) { if (token !in presenting) presenting += token }
    internal fun removePresenting(token: Any) { presenting -= token }

    internal fun tintDimProgress(): Float {
        var max = 0f
        for (i in 0 until tintDimSources.size) {
            val v = tintDimSources[i]().coerceIn(0f, 1f)
            if (v > max) max = v
        }
        return max
    }
}

@Composable
internal fun RegisterTintDimming(shown: Boolean, progress: () -> Float) {
    val host = LocalGlassPresentationHost.current ?: return
    val currentProgress = androidx.compose.runtime.rememberUpdatedState(progress)
    val source = remember { { currentProgress.value() } }
    DisposableEffect(host, shown) {
        if (shown) host.addTintDimmer(source) else host.removeTintDimmer(source)
        onDispose { host.removeTintDimmer(source) }
    }
}

@Composable
internal fun RegisterSheetOcclusion(presented: Boolean) {
    val host = LocalGlassPresentationHost.current ?: return
    val token = remember { Any() }
    DisposableEffect(host, presented) {
        if (presented) host.addSheetOccluder(token) else host.removeSheetOccluder(token)
        onDispose { host.removeSheetOccluder(token) }
    }
}

@Composable
internal fun RegisterPresenting(shown: Boolean) {
    val host = LocalGlassPresentationHost.current ?: return
    if (shown) DisposableEffect(host) {
        val token = Any()
        host.addPresenting(token)
        onDispose { host.removePresenting(token) }
    }
}

@Stable
internal class GlassHostedPresentation {
    private val backgroundBlockers = mutableStateListOf<Any>()
    val blocksBackground: Boolean get() = backgroundBlockers.isNotEmpty()

    fun addBackgroundBlocker(owner: Any) { if (owner !in backgroundBlockers) backgroundBlockers += owner }
    fun removeBackgroundBlocker(owner: Any) { backgroundBlockers -= owner }

    var content: (@Composable () -> Unit)? by mutableStateOf(null)
    var locals: CompositionLocalContext? by mutableStateOf(null)
}

internal val LocalHostedLayer = staticCompositionLocalOf<GlassHostedPresentation?> { null }

internal class PresentationActions(private val active: () -> Boolean) {
    fun guard(action: () -> Unit): () -> Unit = { if (active()) action() }
}

internal val LocalPresentationActions = staticCompositionLocalOf<PresentationActions?> { null }

@Composable
internal fun presentationAction(action: () -> Unit): () -> Unit =
    LocalPresentationActions.current?.guard(action) ?: action

@Composable
internal fun BlockHostedBackground(blocked: Boolean) {
    val layer = LocalHostedLayer.current ?: return
    if (blocked) DisposableEffect(layer) {
        val owner = Any()
        layer.addBackgroundBlocker(owner)
        onDispose { layer.removeBackgroundBlocker(owner) }
    }
}

internal fun Modifier.hideCoveredContent(covered: Boolean): Modifier =
    if (covered) clearAndSetSemantics { } else this

internal val LocalGlassPresentationHost = staticCompositionLocalOf<GlassPresentationHost?> { null }

@Composable
internal fun HostedPresentation(content: @Composable () -> Unit) {
    val host = LocalGlassPresentationHost.current
        ?: error("Menus, popovers and dialogs need a BlazeUI { } host around them, or the variant with a BlazeAnchor")
    val entry = remember { GlassHostedPresentation() }
    entry.locals = currentCompositionLocalContext
    entry.content = content
    DisposableEffect(host, entry) { host.add(entry); onDispose { host.remove(entry) } }
}

@Composable
internal fun GlassPresentationLayer(host: GlassPresentationHost, modifier: Modifier) {
    if (host.entries.isEmpty()) return
    Box(modifier) {
        val blockingIndex = host.topBlockingIndex
        for ((index, entry) in host.entries.withIndex()) key(entry) {
            val content = entry.content
            val locals = entry.locals
            if (content != null && locals != null) CompositionLocalProvider(locals) {
                CompositionLocalProvider(LocalHostedLayer provides entry) {
                    Box(Modifier.hideCoveredContent(index < blockingIndex), propagateMinConstraints = true) { content() }
                }
            }
        }
    }
}

@Stable
internal class GlassPresentationClock {
    var now by mutableDoubleStateOf(0.0)
    var shown by mutableStateOf(false)
}

internal object GlassPresentationHold {
    @Volatile var seconds: Double? = null
    internal fun step(since: Double, dt: Double): Double = seconds?.let { dt.coerceAtMost((it - since).coerceAtLeast(0.0)) } ?: dt
}

@Composable
internal fun rememberPresentationClock(presented: Boolean, open: (Double) -> Unit, close: (Double) -> Unit,
    settled: (Double) -> Boolean, warmUp: Boolean = false): GlassPresentationClock {
    val clock = remember { GlassPresentationClock() }
    LaunchedEffect(presented) {
        if (!presented && !clock.shown) return@LaunchedEffect
        var start = withFrameNanos { it } / 1e9
        if (warmUp && presented && !clock.shown) { clock.now = start; clock.shown = true; start = withFrameNanos { it } / 1e9 }
        if (presented) { open(start); clock.shown = true } else close(start)
        clock.now = start
        do { clock.now = withFrameNanos { it } / 1e9; GlassPresentationHold.seconds?.let { clock.now = start + it } } while (!settled(clock.now))
        if (!presented) clock.shown = false
    }
    RegisterPresenting(clock.shown)
    return clock
}

internal class GlassFade(private val openStiffness: Double, private val openDamping: Double,
    private val closeStiffness: Double, private val closeDamping: Double) {
    private val track = GlassSpringTrack(0.0)
    var closing = false
        private set
    fun open(now: Double) { closing = false; spring(now, 1.0, openStiffness, openDamping) }
    fun close(now: Double) { closing = true; spring(now, 0.0, closeStiffness, closeDamping) }
    private fun spring(now: Double, to: Double, k: Double, c: Double) {
        val w = kotlin.math.sqrt(k)
        track.animate(now, to, c / (2 * w), 2 * Math.PI / w)
    }
    fun value(now: Double) = track.value(now)
    fun settled(now: Double) = track.settled(now)
}

internal fun DrawScope.drawPresentedGlass(backdrop: GlassBackdrop, own: LayoutCoordinates?, renderer: GlassRenderer,
    rect: Rect, radiusPx: Float, union: GlassShapeUnion? = null, dim: Float = 0f, arrow: GlassArrow? = null,
    scaleX: Float = 1f, scaleY: Float = 1f, windowed: Boolean = true, rimLight: Float = 1f) {
    val source = backdrop.coordinates ?: return
    val self = own ?: return
    if (!source.isAttached || !self.isAttached || backdrop.size == IntSize.Zero) return
    val o = source.localPositionOf(self, Offset.Zero)
    translate(-o.x, -o.y) {
        renderer.draw(this, backdrop.layer, rect.translate(o), radiusPx, radiusPx,
            viewport = Size(backdrop.size.width.toFloat(), backdrop.size.height.toFloat()),
            shapeScaleX = scaleX, shapeScaleY = scaleY,
            union = union?.copy(rect = union.rect.translate(o)), backdropDim = dim,
            arrow = arrow?.copy(tip = arrow.tip + o), windowed = windowed, rimLight = rimLight)
    }
}

internal fun presentationDim(dark: Boolean): Float = if (dark) 0.48f else 0.2f

internal fun vibrantPaint(amount: Float, dark: Boolean): Pair<Color, BlendMode> = when {
    dark -> Color(amount, amount, amount) to BlendMode.Plus
    amount >= 0.9f -> Color.Black to BlendMode.SrcOver
    else -> Color(amount, amount, amount) to BlendMode.Difference
}

internal fun DrawScope.drawVibrantRoundRect(rect: Rect, radiusPx: Float, amount: Float, dark: Boolean) {
    if (amount <= 0f) return
    val (color, mode) = vibrantPaint(amount, dark)
    val path = Path().apply { addRoundRect(RoundRect(rect, CornerRadius(radiusPx))) }
    drawPath(path, color, blendMode = mode)
}

@Composable
internal fun VibrantText(text: String, style: TextStyle, amount: Float, dark: Boolean, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    var width by remember { mutableStateOf(Constraints.Infinity) }
    val layout = remember(text, style, width) { measurer.measure(text, style, constraints = Constraints(maxWidth = width)) }
    val (color, mode) = vibrantPaint(amount, dark)
    androidx.compose.ui.layout.Layout(modifier.drawBehind { drawText(layout, color, blendMode = mode) }) { _, constraints ->
        if (width != constraints.maxWidth) width = constraints.maxWidth
        val result = measurer.measure(text, style, constraints = Constraints(maxWidth = constraints.maxWidth))
        layout(result.size.width, result.size.height) {}
    }
}

@Composable
internal fun VibrantMatrixText(text: String, style: TextStyle, mul: Color, add: Color, sub: Color = Color.Black,
    modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    var width by remember { mutableStateOf(Constraints.Infinity) }
    val layout = remember(text, style, width) { measurer.measure(text, style, constraints = Constraints(maxWidth = width)) }
    androidx.compose.ui.layout.Layout(modifier.drawBehind {
        drawText(layout, mul, blendMode = BlendMode.Multiply)
        if (add != Color.Black) drawText(layout, add, blendMode = BlendMode.Plus)
        if (sub != Color.Black) drawText(layout, sub, blendMode = BlendMode.Difference)
    }) { _, constraints ->
        if (width != constraints.maxWidth) width = constraints.maxWidth
        val result = measurer.measure(text, style, constraints = Constraints(maxWidth = constraints.maxWidth))
        layout(result.size.width, result.size.height) {}
    }
}

internal fun Modifier.presentationTouch(key: Any?, onGesture: (down: Offset, now: Offset, pressed: Boolean) -> Unit): Modifier =
    pointerInput(key) {
        awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false)
            first.consume()
            onGesture(first.position, first.position, true)
            var last = first.position
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                change.consume(); last = change.position
                if (!change.pressed) break
                onGesture(first.position, last, true)
            }
            onGesture(first.position, last, false)
        }
    }
