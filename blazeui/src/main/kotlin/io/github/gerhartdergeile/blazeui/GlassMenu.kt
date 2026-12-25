package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import kotlin.math.roundToInt
import kotlinx.coroutines.withTimeoutOrNull

internal object GlassMenuLayout {
    const val WIDTH = 250f
    const val ROW = 42f
    const val INSET = 10f
    const val TEXT_X = 28f
    const val SYMBOL_TEXT_X = 64f
    const val SYMBOL_CENTER_X = 31f + 18.33f / 2f
    const val BASELINE = 13f + 17f - 2.67f
    const val PICKER_CHECK_X = 21f
    const val PICKER_CHECK_Y = 15f
    const val PICKER_CHECK_WIDTH = 13.33f
    const val PICKER_CHECK_HEIGHT = 12.33f
    val PICKER_CHECK = listOf(Offset(2.86f, 6.54f), Offset(6.14f, 10.6f), Offset(11.63f, 2.05f))
    const val PICKER_CHECK_STROKE = 1.7f
    const val PICKER_TEXT_X = 42.7f
    const val TEXT_TRAILING = 16f
    const val HIGHLIGHT_INSET = 10f
    const val HIGHLIGHT_RADIUS = 21f
    const val CORNER = 32f
    const val SCREEN_MARGIN = 8f
    const val SUBTITLE_ROW = 60f
    const val TWO_LINE_ROW = 62f
    const val DIVIDER = 20f
    const val PICKER_SYMBOL_CENTER_X = 55.7f
    const val PICKER_SYMBOL_TEXT_X = 78f
    const val TEXT_END = 28f
    fun height(rows: Int) = 2 * INSET + ROW * rows
    fun rowTop(row: Int) = INSET + ROW * row
    fun rowAt(x: Float, y: Float, rows: Int): Int {
        if (x < 0 || x > WIDTH) return -1
        val r = kotlin.math.floor((y - INSET) / ROW).toInt()
        return if (r in 0 until rows) r else -1
    }
}

internal class GlassMenuRows(private val heights: List<Float>, private val divided: List<Boolean> = List(heights.size) { false }) {
    private val tops = FloatArray(heights.size)
    val height: Float
    val size get() = heights.size
    init {
        var y = GlassMenuLayout.INSET
        for (i in heights.indices) { if (divided[i]) y += GlassMenuLayout.DIVIDER; tops[i] = y; y += heights[i] }
        height = y + GlassMenuLayout.INSET
    }
    fun top(row: Int) = tops[row]
    fun heightOf(row: Int) = heights[row]
    val lines: List<Float> get() = divided.indices.filter { divided[it] }.map { tops[it] - GlassMenuLayout.DIVIDER / 2 }
    fun rowAt(x: Float, y: Float): Int = if (x < 0 || x > GlassMenuLayout.WIDTH) -1 else tops.indices.firstOrNull { y >= tops[it] && y < tops[it] + heights[it] } ?: -1
    private fun between(position: Double, of: (Int) -> Float): Float {
        if (heights.isEmpty()) return 0f
        val p = position.coerceIn(0.0, heights.lastIndex.toDouble()); val i = p.toInt(); val j = minOf(i + 1, heights.lastIndex)
        return of(i) + (of(j) - of(i)) * (p - i).toFloat()
    }
    fun markTop(position: Double) = between(position) { tops[it] }
    fun markHeight(position: Double) = between(position) { heights[it] }
}

private fun menuTextStart(action: BlazeAlertAction?, hasSymbol: Boolean, aligned: Boolean): Float = when {
    action?.picker != null && hasSymbol || aligned && action?.loading == true -> GlassMenuLayout.PICKER_SYMBOL_TEXT_X
    action?.loading == true -> GlassMenuLayout.SYMBOL_TEXT_X
    action?.picker != null || aligned && !hasSymbol -> GlassMenuLayout.PICKER_TEXT_X
    hasSymbol -> GlassMenuLayout.SYMBOL_TEXT_X
    else -> GlassMenuLayout.TEXT_X
}

private fun menuTextWidth(textStart: Float, wrapTitles: Boolean): Float =
    GlassMenuLayout.WIDTH - textStart - if (wrapTitles) GlassMenuLayout.TEXT_END else GlassMenuLayout.TEXT_TRAILING

@Composable
private fun rememberMenuRows(items: List<String>, itemSymbol: (Int) -> BlazeSymbol?, wrapTitles: Boolean): GlassMenuRows {
    val action = LocalMenuActions.current
    val measurer = rememberTextMeasurer()
    val bold = blazeBoldText()
    val style = BlazeTextStyle.Body.textStyle(Color.Black, bold)
    val density = LocalDensity.current
    val aligned = items.indices.any { action(it)?.picker != null }
    val subtitles = items.indices.map { action(it)?.subtitle != null }
    val divided = items.indices.map { action(it)?.divided == true }
    val starts = items.indices.map { menuTextStart(action(it), itemSymbol(it) != null, aligned) }
    return remember(items, subtitles, divided, starts, wrapTitles, measurer, bold, density) {
        GlassMenuRows(items.mapIndexed { i, text ->
            val room = with(density) { menuTextWidth(starts[i], wrapTitles).dp.roundToPx() }
            when {
                subtitles[i] -> GlassMenuLayout.SUBTITLE_ROW
                wrapTitles && text.length > 18 &&
                    measurer.measure(text, style, maxLines = 2, constraints = Constraints(maxWidth = room), density = density).lineCount > 1 ->
                    GlassMenuLayout.TWO_LINE_ROW
                else -> GlassMenuLayout.ROW
            }
        }, divided)
    }
}

internal enum class GlassMenuSide {
    Button,
    Control,
    Tile,
}

internal val LocalMenuActions = staticCompositionLocalOf<(Int) -> BlazeAlertAction?> { { null } }

internal fun menuRowColor(role: BlazeActionRole, dark: Boolean): Color = when (role) {
    BlazeActionRole.Destructive -> (if (dark) Color(255, 69, 58) else Color(255, 59, 48)).copy(alpha = 0.96f)
    else -> (if (dark) Color.White else Color.Black).copy(alpha = 0.96f)
}

@Composable
fun BlazeMenu(expanded: Boolean, onDismiss: () -> Unit, anchor: BlazeAnchor,
    items: List<String>, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, backdrop: GlassBackdrop = requireGlassBackdrop(LocalGlassBackdrop.current), dark: Boolean = isBlazeDark(),
    itemModifier: (Int) -> Modifier = { Modifier }, itemRole: (Int) -> BlazeActionRole = { BlazeActionRole.Default },
    itemSymbol: (Int) -> BlazeSymbol? = { null }, label: @Composable () -> Unit) =
    BlazeMenu(expanded, onDismiss, anchor, items, onSelect, GlassMenuSide.Button, modifier, backdrop, dark, itemModifier, itemRole, itemSymbol, label)

@Composable
internal fun BlazeMenu(expanded: Boolean, onDismiss: () -> Unit, anchor: BlazeAnchor, items: List<String>, onSelect: (Int) -> Unit, side: GlassMenuSide,
    modifier: Modifier, backdrop: GlassBackdrop, dark: Boolean, itemModifier: (Int) -> Modifier, itemRole: (Int) -> BlazeActionRole,
    itemSymbol: (Int) -> BlazeSymbol?, label: @Composable () -> Unit) {
    val motion = remember { GlassMenuMotion() }
    val wrapTitles = side != GlassMenuSide.Button
    val rows = rememberMenuRows(items, itemSymbol, wrapTitles)
    val heightNow = animateFloatAsState(rows.height, spring(1f, 320f), label = "menu")
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val d = LocalDensity.current.density
    fun layout(): Pair<DoubleArray, DoubleArray>? {
        val b = anchor.boundsIn(own) ?: return null
        val height = heightNow.value
        val lift = anchor.lift()
        val button = doubleArrayOf((b.center.x / d).toDouble(), (b.center.y / d).toDouble(), (b.width * lift / d).toDouble(), (b.height * lift / d).toDouble())
        val screen = (own?.size?.width ?: 0) / d
        val half = GlassMenuLayout.WIDTH / 2
        val lo = half + GlassMenuLayout.SCREEN_MARGIN
        val left = b.left / d; val right = b.right / d
        if (side == GlassMenuSide.Control) {
            val x = (if (b.center.x / d < screen / 2) left - CONTROL_OUTSET + half else right + CONTROL_OUTSET - half).coerceIn(lo, maxOf(lo, screen - lo))
            val upwards = b.center.y > (own?.size?.height ?: 0) / 2f
            val y = if (upwards) b.bottom / d + CONTROL_OUTSET - height / 2 else b.top / d - CONTROL_OUTSET + height / 2
            return button to doubleArrayOf(x.toDouble(), y.toDouble(), GlassMenuLayout.WIDTH.toDouble(), height.toDouble())
        }
        val cx = when {
            side == GlassMenuSide.Tile -> if (b.center.x / d < screen / 2) left + half else right - half
            b.center.x / d > screen - lo -> right - half
            b.center.x / d < lo -> left + half
            else -> b.center.x / d
        }.coerceIn(lo, maxOf(lo, screen - lo))
        val room = (own?.size?.height ?: 0) / d - GlassMenuLayout.SCREEN_MARGIN - height
        val upwards = side == GlassMenuSide.Tile && b.center.y > (own?.size?.height ?: 0) / 2f
        val wanted = if (upwards) (b.bottom / d - height).coerceAtLeast(GlassMenuLayout.SCREEN_MARGIN) else b.top / d
        val top = if (wanted <= room) wanted else maxOf(room, GlassMenuLayout.SCREEN_MARGIN)
        return button to doubleArrayOf(cx.toDouble(), (top + height / 2).toDouble(), GlassMenuLayout.WIDTH.toDouble(), height.toDouble())
    }
    val clock = rememberPresentationClock(expanded, motion::open, motion::close, { t ->
        layout()?.let { (b, m) -> motion.frame(t, b, m).settled } ?: true
    })
    SideEffect { anchor.hidden = clock.shown }
    Box(Modifier.excludedFromBackdrop(backdrop).then(modifier).fillMaxSize().onGloballyPositioned { own = it }) {
        if (!clock.shown) return@Box
        val frame = { layout()?.let { (b, m) -> motion.frame(clock.now, b, m, anchor.glass?.invoke()?.radius) } }
        GlassMenuBody(expanded, frame, own, backdrop, items, dark, onDismiss, onSelect, anchor, itemModifier = itemModifier,
            itemRole = itemRole, itemSymbol = itemSymbol, source = label, rest = { layout()?.second }, rows = rows, wrapTitles = wrapTitles)
    }
}

private const val CONTROL_OUTSET = 8f

@Composable
private fun GlassMenuBody(open: Boolean, frame: () -> GlassMenuFrame?, own: LayoutCoordinates?, backdrop: GlassBackdrop,
    items: List<String>, dark: Boolean, onDismiss: () -> Unit, onSelect: (Int) -> Unit, anchor: BlazeAnchor, dim: () -> Float = { 0f },
    drag: GlassElementDrag? = null, itemModifier: (Int) -> Modifier,
    itemRole: (Int) -> BlazeActionRole = { BlazeActionRole.Default },
    itemSymbol: (Int) -> BlazeSymbol? = { null },
    rest: () -> DoubleArray?, source: (@Composable () -> Unit)?, rows: GlassMenuRows, wrapTitles: Boolean = false) {
    val height = rows.height
    BlockHostedBackground(open)
    val action = LocalMenuActions.current
    val short = minOf(GlassMenuLayout.WIDTH, height)
    val profile = remember(short, dark) { GlassProfile.surface(short, dark) }
    val optics = remember(short, dark) { GlassOptics.surface(short, dark) }
    val wide = remember(dark) { GlassProfile.surface(GlassMenuLayout.WIDTH, dark) to GlassOptics.surface(GlassMenuLayout.WIDTH, dark) }
    val renderer = rememberGlassRenderer(profile, optics, 0, null)
    val d = LocalDensity.current.density
    var row by remember { mutableStateOf(-1) }
    var finger by remember { mutableStateOf<GlassFinger?>(null) }
    val press = GlassPressProfile.MENU
    val mw = GlassMenuLayout.WIDTH.toDouble(); val mh = height.toDouble()
    val flexState = rememberGlassMenuFlex(mw, mh, MENU_ANCHOR) {
        finger?.let { GlassMenuFinger(it.down.x.toDouble(), it.down.y.toDouble(), it.now.x.toDouble(), it.now.y.toDouble()) }
    }
    fun resting(): GlassFinger? = anchor.resting?.let { window ->
        val m = rest(); val p = own?.takeIf { it.isAttached }?.windowToLocal(window)
        if (m == null || p == null) null else (p / d - Offset((m[0] - m[2] / 2).toFloat(), (m[1] - m[3] / 2).toFloat())).let { GlassFinger(it, it) }
    }
    val glow = rememberGlassGlow(press) {
        (finger ?: resting())?.let {
            (it.now.x.toDouble().coerceIn(0.0, mw) to it.now.y.toDouble().coerceIn(0.0, mh)) to
                (it.now - it.down).getDistance().toDouble()
        }
    }
    val glowEffect = remember { GlassGlowEffect() }
    val lens = remember { GlassMenuLens() }
    val select by rememberUpdatedState(onSelect)
    val dismiss by rememberUpdatedState(onDismiss)
    val itemsNow by rememberUpdatedState(items)
    val actionsNow by rememberUpdatedState(action)
    val rowsNow by rememberUpdatedState(rows)
    val restNow by rememberUpdatedState(rest)
    val openNow by rememberUpdatedState(open)
    fun selectable(i: Int) = openNow && i in itemsNow.indices && actionsNow(i)?.enabled != false
    fun choose(i: Int): Boolean {
        if (!selectable(i)) return false
        select(i)
        dismiss()
        return true
    }
    val view = LocalView.current
    val scrub = remember { GlassScrub() }
    val highlight = remember { GlassRowHighlight() }
    var highlightNow by remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(open) { if (open) { scrub.end(); row = -1; highlight.reset() } }
    LaunchedEffect(row) {
        highlightNow = withFrameNanos { it } / 1e9
        highlight.mark(highlightNow, row)
        while (!highlight.settled(highlightNow)) highlightNow = withFrameNanos { it } / 1e9
    }
    fun menuPoint(p: Offset): Offset? = restNow()?.let { m -> p / d - Offset((m[0] - m[2] / 2).toFloat(), (m[1] - m[3] / 2).toFloat()) }
    fun onMenu(p: Offset): Boolean = menuPoint(p)?.let { it.x in 0f..GlassMenuLayout.WIDTH && it.y in 0f..rowsNow.height } ?: false
    fun scrubTo(p: Offset, began: Boolean) {
        val r = menuPoint(p)?.let { rowsNow.rowAt(it.x, it.y) }?.takeIf(::selectable) ?: -1
        if (scrub.move(r, began)) view.performHapticFeedback(SELECTION_TICK)
        row = r
    }
    fun scrubEnd(run: Boolean) {
        val r = scrub.end()
        if (!run || !choose(r)) row = -1
    }
    var heldScrubs by remember { mutableStateOf(false) }
    DisposableEffect(open, own) {
        if (open) anchor.onHeldFinger = { window, up ->
            val o = own
            val p = if (o == null || !o.isAttached || window == Offset.Unspecified) null else o.windowToLocal(window)
            if (p != null && !up) {
                drag?.move(p, onMenu(p))
                if (heldScrubs) {
                    scrubTo(p, false)
                    menuPoint(p)?.let { finger = finger?.copy(now = it) }
                } else if (onMenu(p)) {
                    heldScrubs = true
                    scrubTo(p, true)
                    menuPoint(p)?.let { finger = GlassFinger(it, it) }
                }
            }
            if (up || p == null) { drag?.end(); if (heldScrubs) { finger = null; scrubEnd(p != null) }; heldScrubs = false }
        }
        onDispose { anchor.onHeldFinger = null; if (heldScrubs) finger = null; heldScrubs = false }
    }
    val touch = if (!open) Modifier else Modifier.pointerInput(items) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val inside = onMenu(down.position)
            val draggable = drag != null && (inside || drag.contains(down.position))
            var scrubbing = inside
            var moved = false
            var tap = !inside
            var released = false
            try {
                if (inside) {
                    menuPoint(down.position)?.let { finger = GlassFinger(it, it) }
                    scrubTo(down.position, true)
                }
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    val cancelled = !c.pressed && c.isConsumed
                    c.consume()
                    val travel = (c.position - down.position).getDistance() / density
                    if (travel > GlassTap.MOVEMENT || (draggable && travel > GlassContextPan.HYSTERESIS)) tap = false
                    if (travel > GlassMenuPress.HANDOFF) moved = true
                    if (inside) menuPoint(c.position)?.let { p -> finger = finger?.copy(now = p) }
                    if (moved && draggable) drag.move(c.position, onMenu(c.position))
                    if (scrubbing) scrubTo(c.position, false)
                    else if (moved && onMenu(c.position)) { scrubbing = true; tap = false; scrubTo(c.position, true) }
                    if (!c.pressed) {
                        released = !cancelled
                        if (released && tap && c.uptimeMillis - down.uptimeMillis <= GlassTap.DURATION_MS) dismiss()
                        break
                    }
                }
            } finally {
                finger = null
                drag?.end()
                if (scrubbing) scrubEnd(released)
            }
        }
    }
    fun rectOf(s: GlassMorphShape) = Rect(((s.cx - s.width / 2) * d).toFloat(), ((s.cy - s.height / 2) * d).toFloat(),
        ((s.cx + s.width / 2) * d).toFloat(), ((s.cy + s.height / 2) * d).toFloat())
    fun flexed(s: GlassMorphShape): Rect = flexState.value.let { x -> rectOf(s.copy(cx = s.cx + x.driftX * x.scaleX,
        cy = s.cy + x.driftY * x.scaleY + s.height / 2 * (x.scaleY - 1) * MENU_ANCHOR, width = s.width * x.scaleX, height = s.height * x.scaleY)) }
    fun grown(r: Rect, f: GlassMenuFrame): Rect = f.contentScale.toFloat().let { k ->
        Rect(r.center.x - r.width / 2 * k, r.center.y - r.height / 2 * k, r.center.x + r.width / 2 * k, r.center.y + r.height / 2 * k) }
    val reach = ((profile.shadowOffsetY + 3f * profile.shadowRadius).coerceAtLeast(8f) + 8f) * d
    val region = remember(reach) { MenuRegion() }
    val area by remember(region, reach, own) { derivedStateOf {
        val f = frame(); val whole = own?.size
        if (f == null || whole == null) region.reset() else region.hold(listOfNotNull(
            rest()?.let { m -> Rect(((m[0] - m[2] / 2) * d).toFloat(), ((m[1] - m[3] / 2) * d).toFloat(), ((m[0] + m[2] / 2) * d).toFloat(), ((m[1] + m[3] / 2) * d).toFloat()) },
            flexed(f.menu), grown(flexed(f.menu), f), f.source?.let { rectOf(it) }, f.source?.let { grown(rectOf(it), f) }), reach, whole)
    } }
    Box(Modifier.fillMaxSize().then(touch)) {
        Box(region.part { area }.graphicsLayer {
        val o = area.topLeft.toOffset()
        val g = glow.value
        val f = if (g.visible) frame() else null
        renderEffect = if (f == null) null else {
            val r = flexed(f.menu).translate(-o); val x = flexState.value; val k = f.menu.scale.toFloat() * d
            glowEffect.effect(g, press, minOf(mw, mh), r, (f.menu.radius * d).toFloat(), r.left to r.top,
                (k * x.scaleX.toFloat()) to (k * x.scaleY.toFloat()), x.scaleX.toFloat() to x.scaleY.toFloat(), littleGain = GlassGlowSpec.littleGain(dark))
        }
    }.then(region.whole { area }).drawBehind {
        val f = frame() ?: return@drawBehind
        val p = f.progress.toFloat()
        val x = flexState.value
        val button = if (source != null) anchor.glass?.invoke() else null
        if (button != null || p > 0.002f) {
            if (button == null) renderer.setMaterial(profile.withPresence(p, f.depth.toFloat(), f.captureScale), optics.withPresence(p, f.depth.toFloat()), tiles = true)
            else {
                val b = f.fromButton.toFloat()
                renderer.setMaterial(profile.meltingFrom(button.profile.meltingFrom(wide.first, b), p, f.depth.toFloat()),
                    optics.meltingFrom(button.optics.meltingFrom(wide.second, b), p, f.depth.toFloat()), tiles = true)
            }
            drawPresentedGlass(backdrop, own, renderer, flexed(f.menu), (f.menu.radius * d).toFloat(),
                scaleX = x.scaleX.toFloat(), scaleY = x.scaleY.toFloat(),
                union = f.source?.takeIf { f.softness > 0.1 || button != null && p < 0.9f }?.let { GlassShapeUnion(rectOf(it), (it.radius * d).toFloat(), smoothnessDp = 0f, softnessDp = f.softness.toFloat()) },
                dim = dim(), windowed = true)
        }
        val mark = (highlight.alpha(highlightNow) * f.listAlpha).toFloat()
        if (mark > 0.002f) {
            val sc = f.menu.scale.toFloat() * d
            val r = flexed(f.menu)
            val sx = sc * x.scaleX.toFloat(); val sy = sc * x.scaleY.toFloat()
            val position = highlight.position(highlightNow)
            val top = r.top + rows.markTop(position) * sy
            drawVibrantRoundRect(Rect(r.left + GlassMenuLayout.HIGHLIGHT_INSET * sx, top, r.right - GlassMenuLayout.HIGHLIGHT_INSET * sx,
                top + rows.markHeight(position) * sy), GlassMenuLayout.HIGHLIGHT_RADIUS * sy, fillAmount(dark) * mark, dark)
        }
    })
        Box(region.part { area }.graphicsLayer {
            val f = frame(); val o = area.topLeft.toOffset()
            renderEffect = if (f == null || (f.lens < 0.05 && f.contentScale <= 1.001 && f.softness < 1.0)) null else lens.effect(rectOf(f.menu).translate(-o), (f.menu.radius * d).toFloat(),
                f.source?.let { rectOf(it).translate(-o) }, ((f.source?.radius ?: 0.0) * d).toFloat(), f.lens.toFloat(), f.lensHeight.toFloat(), f.softness.toFloat(), d)
        }.then(region.whole { area })) {
        Box(Modifier.fillMaxSize().drawWithContent {
            val f = frame() ?: return@drawWithContent
            val path = Path().apply { addRoundRect(RoundRect(grown(flexed(f.menu), f), CornerRadius((f.menu.radius * f.contentScale * d).toFloat()))) }
            clipPath(path) { this@drawWithContent.drawContent() }
        }) {
            Box(Modifier.requiredSize(GlassMenuLayout.WIDTH.dp, height.dp).graphicsLayer {
                val f = frame() ?: return@graphicsLayer
                transformOrigin = TransformOrigin(0f, 0f)
                val x = flexState.value
                scaleX = (f.menu.scale * x.scaleX * f.contentScale).toFloat(); scaleY = (f.menu.scale * x.scaleY * f.contentScale).toFloat()
                val r = grown(flexed(f.menu), f)
                translationX = r.left; translationY = r.top
                alpha = f.listAlpha.toFloat()
                renderEffect = blurOf(f.blur / scaleX, 4.0 * (1 - f.progress).coerceIn(0.0, 1.0), density)
            }) {
                val aligned = items.indices.any { action(it)?.picker != null }
                rows.lines.forEach { y -> Box(Modifier.offset(0.dp, (y - 0.25f).dp).requiredSize(GlassMenuLayout.WIDTH.dp, 0.5.dp).background((if (dark) Color.White else Color.Black).copy(alpha = 0.2f))) }
                items.forEachIndexed { i, text ->
                    val extra = action(i)
                    val rowColor = menuRowColor(itemRole(i), dark).let { if (extra?.enabled == false) it.copy(alpha = 0.3f) else it }
                    val picker = extra?.picker
                    val sym = itemSymbol(i)
                    Box(Modifier.offset(0.dp, rows.top(i).dp).requiredSize(GlassMenuLayout.WIDTH.dp, rows.heightOf(i).dp)
                        .then(itemModifier(i)).semantics {
                            role = Role.Button
                            if (extra?.enabled == false || !open) disabled() else onClick { choose(i) }
                        }) {
                        val textX = menuTextStart(extra, sym != null, aligned)
                        val lines = if (rows.heightOf(i) == GlassMenuLayout.TWO_LINE_ROW) 2 else 1
                        val availableTextWidth = menuTextWidth(textX, wrapTitles).dp
                        BasicText(text,
                            Modifier.offset(textX.dp, (10.67f + 20.33f / 2 - BlazeTextStyle.Body.lineHeight / 2).dp)
                                .widthIn(max = availableTextWidth),
                            style = BlazeTextStyle.Body.textStyle(rowColor, blazeBoldText()), maxLines = lines,
                            overflow = TextOverflow.Ellipsis)
                        extra?.subtitle?.let {
                            BasicText(it, Modifier.offset(textX.dp, 31.dp).widthIn(max = availableTextWidth),
                                style = BlazeTextStyle.Footnote.textStyle(GlassListColors.secondaryLabel(dark), blazeBoldText()),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (picker == true) {
                            Canvas(Modifier.offset(GlassMenuLayout.PICKER_CHECK_X.dp, GlassMenuLayout.PICKER_CHECK_Y.dp)
                                .size(GlassMenuLayout.PICKER_CHECK_WIDTH.dp, GlassMenuLayout.PICKER_CHECK_HEIGHT.dp)) {
                                val (a, b, c) = GlassMenuLayout.PICKER_CHECK
                                drawPath(Path().apply { moveTo(a.x * density, a.y * density); lineTo(b.x * density, b.y * density); lineTo(c.x * density, c.y * density) },
                                    rowColor, style = Stroke(GlassMenuLayout.PICKER_CHECK_STROKE * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                        if (extra?.loading == true) GlassSpinner(if (dark) Color.White else Color.Black, 1f, Modifier
                            .offset(((if (aligned) GlassMenuLayout.PICKER_SYMBOL_CENTER_X else GlassMenuLayout.SYMBOL_CENTER_X) - 10f).dp, (GlassMenuLayout.ROW / 2f - 10f).dp))
                        if (sym != null) {
                            val ios = sym.iosDrawingMetrics
                            Box(Modifier.matchParentSize().layout { m, c ->
                                val p = m.measure(c.copy(minWidth = 0, minHeight = 0))
                                val top = if (ios != null) (GlassMenuLayout.BASELINE - ios.height + ios.baseline).dp.toPx()
                                    else GlassMenuLayout.ROW.dp.toPx() / 2f - p.height / 2f
                                layout(c.maxWidth, c.maxHeight) {
                                    p.place(((if (picker != null) GlassMenuLayout.PICKER_SYMBOL_CENTER_X else GlassMenuLayout.SYMBOL_CENTER_X).dp.toPx() - p.width / 2f).roundToInt(), top.roundToInt())
                                }
                            }) {
                                CompositionLocalProvider(LocalBlazeContentColor provides rowColor) {
                                    BlazeSymbolView(sym, style = BlazeTextStyle.Body)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (source != null) Box(Modifier.fillMaxSize().drawWithContent {
            val f = frame() ?: return@drawWithContent
            val shape = f.source ?: return@drawWithContent
            val path = Path().apply { addRoundRect(RoundRect(grown(rectOf(shape), f), CornerRadius((shape.radius * f.contentScale * d).toFloat()))) }
            clipPath(path) { this@drawWithContent.drawContent() }
        }) { Box(Modifier.graphicsLayer {
            val f = frame() ?: return@graphicsLayer
            val s = f.source ?: return@graphicsLayer
            val l = f.label ?: return@graphicsLayer
            scaleX = (l.scale * f.contentScale).toFloat(); scaleY = scaleX
            translationX = ((s.cx + (l.cx - s.cx) * f.contentScale) * d).toFloat() - size.width / 2
            translationY = ((s.cy + (l.cy - s.cy) * f.contentScale) * d).toFloat() - size.height / 2
            alpha = f.labelAlpha.toFloat()
            renderEffect = blurOf(f.blur / scaleX, 4.0 * f.progress.coerceIn(0.0, 1.0), density)
        }) { source() } }
        }
    }
}

private class MenuRegion {
    private var held = IntRect.Zero
    private var room = IntSize.Zero
    fun reset(): IntRect { held = IntRect.Zero; return held }
    fun hold(shapes: List<Rect>, reach: Float, whole: IntSize): IntRect {
        fun down(v: Float) = kotlin.math.floor(v / STEP).toInt() * STEP
        for (s in shapes) if (!s.isEmpty) {
            val left = down(s.left - reach).coerceIn(0, whole.width); val top = down(s.top - reach).coerceIn(0, whole.height)
            val r = IntRect(left, top, (down(s.right + reach) + STEP).coerceIn(left, whole.width), (down(s.bottom + reach) + STEP).coerceIn(top, whole.height))
            held = if (held.isEmpty) r else IntRect(minOf(held.left, r.left), minOf(held.top, r.top), maxOf(held.right, r.right), maxOf(held.bottom, r.bottom))
        }
        return held
    }

    fun part(area: () -> IntRect): Modifier = Modifier.layout { m, c ->
        room = IntSize(c.maxWidth, c.maxHeight)
        val a = area(); val p = m.measure(Constraints.fixed(a.width, a.height))
        layout(room.width, room.height) { p.place(a.left, a.top) }
    }

    fun whole(area: () -> IntRect): Modifier = Modifier.layout { m, c ->
        val a = area(); val p = m.measure(Constraints.fixed(room.width, room.height))
        layout(c.maxWidth, c.maxHeight) { p.place(-a.left, -a.top) }
    }
    private companion object { const val STEP = 64 }
}

private fun blurOf(whole: Double, own: Double, density: Float): androidx.compose.ui.graphics.RenderEffect? {
    val r = ((kotlin.math.hypot(whole, own) * density - 0.5) / 0.57735).toFloat()
    return if (r < 0.1f) null else BlurEffect(r, r, androidx.compose.ui.graphics.TileMode.Decal)
}

private const val CONTEXT_SIDE_GAP = 20.0
private const val CONTEXT_MENU_GAP = 16.0
private const val CONTEXT_EDGE = 16.0

private const val MENU_ANCHOR = 1.0

private class GlassElementDrag(val contains: (Offset) -> Boolean, val onMove: (Offset) -> Unit, val onEnd: () -> Unit) {
    private var from: Offset? = null

    fun move(p: Offset, onMenu: Boolean) {
        val start = from ?: if (contains(p)) p.also { from = it } else return
        if (!onMenu) onMove(p - start)
    }
    fun end() { if (from != null) { from = null; onEnd() } }
}

internal fun fillAmount(dark: Boolean) = if (dark) 0.11f else 0.12f

/** State of a context menu: the pressed element ([contextMenu]) and the menu ([BlazeContextMenu]) share it. */
@Stable
class BlazeContextMenuState {
    val anchor = BlazeAnchor()
    /** True while the menu is open. */
    var expanded by mutableStateOf(false)
    internal var pressing by mutableStateOf(false)
}

@Composable
fun rememberBlazeContextMenuState(): BlazeContextMenuState = remember { BlazeContextMenuState() }

/** Modifier for SwiftUI's `.contextMenu`: a long press on this element lifts it and opens the context menu of [state], see [GlassContextPress]. */
fun Modifier.contextMenu(state: BlazeContextMenuState): Modifier = composed {
    val view = LocalView.current
    blazeAnchor(state.anchor).pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var at = down.position
            suspend fun AwaitPointerEventScope.ends(seconds: Double): Boolean? = withTimeoutOrNull((seconds * 1000).toLong()) {
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                    at = c.position
                    if (!c.pressed || c.isConsumed || (at - down.position).getDistance() > GlassMenuPress.MOVEMENT * density) return@withTimeoutOrNull true
                }
                @Suppress("UNREACHABLE_CODE") true
            }
            if (ends(GlassContextPress.EFFECT_START) != null) return@awaitEachGesture
            state.pressing = true
            try {
                if (ends(GlassContextPress.OPEN - GlassContextPress.EFFECT_START) == null) {
                    view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                    state.expanded = true
                    state.pressing = false
                    followHeldFinger(state.anchor, down.id, at)
                }
            } finally { state.pressing = false }
        }
    }
}

/**
 * Context menu as SwiftUI's `.contextMenu`, for an element with [contextMenu]: the element ([preview], drawn in place) lifts and grows, the
 * screen dims, and the glass list grows from behind it. Lower level of the [contextMenu] with buttons: place it
 * over the content, filling the screen.
 */
@Composable
fun BlazeContextMenu(state: BlazeContextMenuState, items: List<String>, onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier, backdrop: GlassBackdrop = requireGlassBackdrop(LocalGlassBackdrop.current), dark: Boolean = isBlazeDark(), itemModifier: (Int) -> Modifier = { Modifier },
    itemRole: (Int) -> BlazeActionRole = { BlazeActionRole.Default }, itemSymbol: (Int) -> BlazeSymbol? = { null },
    preview: @Composable () -> Unit) {
    val motion = remember { GlassContextMenuMotion() }
    val rows = rememberMenuRows(items, itemSymbol, wrapTitles = false)
    val height = rows.height
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val d = LocalDensity.current.density
    val compact = isCompactHeight()
    val side = horizontalSafeArea()
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val safeTop = insets.calculateTopPadding().value
    val safeBottom = if (compact) maxOf(20f, insets.calculateBottomPadding().value) else insets.calculateBottomPadding().value
    /** The element where it rests (pt: centre, size), the menu (centre, size) and the open element (centre, scale). */
    fun layout(): Triple<DoubleArray, DoubleArray, DoubleArray>? {
        val b = state.anchor.boundsIn(own) ?: return null
        val content = doubleArrayOf((b.center.x / d).toDouble(), (b.center.y / d).toDouble(), (b.width / d).toDouble(), (b.height / d).toDouble())
        val screenW = ((own?.size?.width ?: 0) / d).toDouble(); val screenH = ((own?.size?.height ?: 0) / d).toDouble()
        val w = GlassMenuLayout.WIDTH.toDouble(); val h = height.toDouble()
        val grow = GlassContextPress.openScale(maxOf(content[2], content[3]))
        if (compact) {
            val gap = CONTEXT_SIDE_GAP
            val scale = minOf(grow, (screenW - 2 * side - w - gap) / content[2]).coerceAtLeast(0.1)
            val pw = content[2] * scale; val ph = content[3] * scale
            val groupW = pw + gap + w
            val left = side + ((screenW - 2 * side - groupW) / 2).coerceAtLeast(0.0)
            var top = content[1] - ph / 2
            val bottom = top + maxOf(ph, h)
            if (bottom > screenH - safeBottom) top -= bottom - (screenH - safeBottom)
            top = maxOf(top, safeTop.toDouble())
            return Triple(content, doubleArrayOf(left + pw + gap + w / 2, top + h / 2, w, h), doubleArrayOf(left + pw / 2, top + ph / 2, scale))
        }
        val scale = minOf(grow, maxOf(1.0, (screenW - 2 * CONTEXT_EDGE) / content[2]))
        val ph = content[3] * scale
        val half = GlassMenuLayout.WIDTH / 2
        val lo = half + GlassMenuLayout.SCREEN_MARGIN
        val cx = (b.center.x / d).coerceIn(lo, maxOf(lo, screenW.toFloat() - lo)).toDouble()
        val below = content[1] + ph / 2 + CONTEXT_MENU_GAP
        val menuTop = if (below + h <= screenH - safeBottom) below
            else maxOf(safeTop.toDouble(), content[1] - ph / 2 - CONTEXT_MENU_GAP - h)
        return Triple(content, doubleArrayOf(cx, menuTop + h / 2, w, h), doubleArrayOf(content[0], content[1], scale))
    }
    fun side(): Double = layout()?.first?.let { maxOf(it[2], it[3]) } ?: 1.0
    /** Where the open element stands: its own scale and place blended in with the menu's progress [k]. */
    fun opened(now: Double): Triple<Double, Double, Double>? {
        val (c, _, o) = layout() ?: return null
        val k = motion.platter(now)
        val s = motion.scale(now, side()) + (o[2] - GlassContextPress.openScale(side())) * k
        return Triple((o[0] - c[0]) * k, (o[1] - c[1]) * k, s)
    }
    val active = state.pressing || state.expanded
    val clock = remember { GlassPresentationClock() }
    LaunchedEffect(state.pressing, state.expanded) {
        if (!active && !clock.shown) return@LaunchedEffect
        val start = withFrameNanos { it } / 1e9
        when {
            state.expanded -> motion.open(start, side())
            state.pressing -> motion.press(start - GlassContextPress.EFFECT_START)
            motion.pressing -> motion.cancelPress(start, side())
            else -> motion.close(start)
        }
        clock.shown = true; clock.now = start
        do { clock.now = withFrameNanos { it } / 1e9; if (!state.pressing) GlassPresentationHold.seconds?.let { clock.now = start + it } } while (!motion.settled(clock.now))
        if (!active) clock.shown = false
    }
    SideEffect { state.anchor.hidden = clock.shown }
    var travel by remember { mutableStateOf<Offset?>(null) }
    var dragged by remember { mutableStateOf(false) }
    LaunchedEffect(dragged) {
        if (!dragged) return@LaunchedEffect
        var applied: Offset? = null
        while (true) {
            val now = withFrameNanos { it } / 1e9
            val t = travel
            if (t != applied) {
                if (t == null) motion.endPan(now) else motion.pan(now, t.x.toDouble(), t.y.toDouble())
                applied = t
            }
            clock.now = now
            if (t == null && motion.settled(now)) break
        }
        dragged = false
    }
    val drag = remember(d) {
        GlassElementDrag({ p ->
            layout()?.let { (c, _, o) ->
                kotlin.math.abs(p.x / d - o[0]) <= c[2] * o[2] / 2 && kotlin.math.abs(p.y / d - o[1]) <= c[3] * o[2] / 2
            } ?: false
        }, { travel = it / d; dragged = true }, { travel = null })
    }
    Box(Modifier.excludedFromBackdrop(backdrop).then(modifier).fillMaxSize().onGloballyPositioned { own = it }) {
        if (!clock.shown) return@Box
        val dim = { motion.dim(clock.now).toFloat() * presentationDim(dark) }
        Box(Modifier.fillMaxSize().drawBehind { dim().let { if (it > 0f) drawRect(Color.Black.copy(alpha = it)) } })
        val place: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {
            val b = state.anchor.boundsIn(own)
            val o = opened(clock.now)
            if (b == null || o == null) alpha = 0f else {
                val s = o.third.toFloat()
                translationX = b.center.x + ((motion.panX(clock.now) + o.first) * d).toFloat() - size.width / 2
                translationY = b.center.y + ((motion.panY(clock.now) + o.second) * d).toFloat() - size.height / 2
                scaleX = s; scaleY = s
            }
        }
        val shade = remember { android.graphics.Paint().apply { isAntiAlias = true; color = android.graphics.Color.BLACK } }
        Box(Modifier.fillMaxSize().drawBehind {
            val k = motion.platter(clock.now).toFloat()
            val b = state.anchor.boundsIn(own)
            val o = opened(clock.now)
            if (k <= 0.002f || b == null || o == null) return@drawBehind
            val s = o.third.toFloat()
            val c = b.center + Offset(((motion.panX(clock.now) + o.first) * d).toFloat(), ((motion.panY(clock.now) + o.second) * d).toFloat())
            val r = Rect(c.x - b.width * s / 2, c.y - b.height * s / 2, c.x + b.width * s / 2, c.y + b.height * s / 2)
            val corner = GlassContextPress.PLATTER_CORNER * k * d * s
            val sigma = GlassContextPress.PLATTER_SHADOW_RADIUS * d * s
            shade.alpha = (255 * GlassContextPress.PLATTER_SHADOW_OPACITY * k).toInt()
            shade.maskFilter = android.graphics.BlurMaskFilter((sigma - 0.5f) / 0.57735f, android.graphics.BlurMaskFilter.Blur.NORMAL)
            val hole = Path().apply { addRoundRect(RoundRect(r, CornerRadius(corner))) }
            clipPath(hole, androidx.compose.ui.graphics.ClipOp.Difference) {
                drawContext.canvas.nativeCanvas.drawRoundRect(r.left, r.top, r.right, r.bottom, corner, corner, shade)
            }
        })
        GlassMenuBody(state.expanded, { layout()?.let { (c, m, o) ->
            motion.frame(clock.now, doubleArrayOf(o[0], o[1], c[2] * o[2], c[3] * o[2]), m) } }, own, backdrop, items, dark,
            { state.expanded = false }, onSelect, state.anchor, dim = dim, drag = drag, itemModifier = itemModifier,
            itemRole = itemRole, itemSymbol = itemSymbol, rest = { layout()?.second }, source = null, rows = rows)
        Box(Modifier.graphicsLayer {
            place()
            alpha = 0.3f * motion.shadow(clock.now, side()).toFloat() * (1 - motion.platter(clock.now).toFloat())
            val r = 20f * density / 0.57735f
            renderEffect = android.graphics.RenderEffect.createBlurEffect(r, r,
                android.graphics.RenderEffect.createColorFilterEffect(android.graphics.BlendModeColorFilter(
                    android.graphics.Color.BLACK, android.graphics.BlendMode.SRC_IN)), android.graphics.Shader.TileMode.DECAL).asComposeRenderEffect()
        }) { preview() }
        Box(Modifier.graphicsLayer(place)) { preview() }
    }
}
