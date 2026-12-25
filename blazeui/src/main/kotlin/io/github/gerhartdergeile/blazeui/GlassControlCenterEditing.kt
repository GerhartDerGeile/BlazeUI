package io.github.gerhartdergeile.blazeui

import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal object ControlEditMotion {
    const val TOP = 33f
    val rise = spring<Float>(1f, (2 * PI / 0.3).let { it * it }.toFloat())
    const val RISE_AFTER_MS = 190L
    val header = spring<Float>(1f, 584f)
    val badge = spring<Float>(0.9f, 619.596f)
    fun <T> move(): AnimationSpec<T> = spring(0.85f, 168.211f)
    val lift = spring<Float>(0.707f, 195f)
    const val LIFTED = 1.1f
    const val LIFT_AFTER_MS = 160L
    const val REST_MS = 270L
    const val REST_REACH = 8f
    const val TURN_AFTER_MS = 1000L
    const val TURN_REACH = 56f
    val ease = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
    const val REMOVE_MS = 200
    val sink = spring<Float>(1f, 584f)
    val plain = spring<Float>(1f, 438.649f)
    const val BORDER = 0.08f
    const val PULSE = 0.22f
    val leave = tween<Float>(100, easing = ease)
    const val ENDS_AFTER_MS = 30_000
    val follow = spring<Size>(1f, (2 * PI / 0.2).let { it * it }.toFloat())
    val followBorder = spring<Size>(1f, (2 * PI / 0.36).let { it * it }.toFloat())
    val grab = spring<Float>(1f, 2131.4f)
    val letGo = spring<Float>(0.5f, 327.08f)
    const val FORM_MS = 300
}

internal object ControlStretch {
    private const val INSET = 8.33f
    private const val BELOW = 16.0
    private const val ABOVE = 24.0

    fun glass(pulled: Float, least: Float, most: Float): Float = (pulled - INSET).let { x -> when {
        x < least -> least - ControlCenterPull.rubber((least - x).toDouble(), BELOW).toFloat()
        x > most -> most + ControlCenterPull.rubber((x - most).toDouble(), ABOVE).toFloat()
        else -> x
    } }
    fun border(pulled: Float, least: Float, most: Float): Float = (pulled - INSET).coerceIn(least, most)

    fun distance(w: Float, h: Float, sw: Float, sh: Float): Float {
        val pw = w.coerceAtLeast(1f); val ph = h.coerceAtLeast(1f)
        val pulled = pw * ph; val cand = sw * sh
        val inter = minOf(pw, sw) * minOf(ph, sh)
        val union = pulled + cand - inter
        return (union - inter) / (pulled + cand)
    }
}

@Stable
internal class ControlEditing(val customization: BlazeControlCenterCustomization) {
    val active get() = customization.isEditing
    private val risen = Animatable(0f)
    val rise get() = risen.value
    private val headerShown = Animatable(1f)
    val header get() = headerShown.value
    private val plainness = Animatable(0f)
    val plain get() = plainness.value
    var pulse by mutableFloatStateOf(0f)
        private set
    private var touched by mutableLongStateOf(0L)
    fun touch() { touched = SystemClock.uptimeMillis() }
    private val marks = HashMap<String, ControlMarks>()
    fun marks(key: String) = marks.getOrPut(key) { ControlMarks() }
    val moving get() = active || rise > 0f

    var pages: List<ControlPage> = emptyList()
    var origin = Offset.Zero
    var height = 0f

    class Held(val key: String, val size: Size, at: Offset, private val grab: Offset) {
        var at by mutableStateOf(at)
        val scale = Animatable(1f)
        var carried by mutableStateOf(false)
        var landing by mutableStateOf(false)
        fun follow(finger: Offset) { at = finger - grab }
    }
    var held by mutableStateOf<Held?>(null)
        private set
    val carrying get() = held?.let { it.carried && !it.landing } == true
    class Stretched(val key: String, size: Size) {
        var pulled by mutableStateOf(false)
        var glass by mutableStateOf(size)
        var border by mutableStateOf(size)
    }
    var stretched by mutableStateOf<Stretched?>(null)
        private set
    val stretching get() = stretched?.pulled == true
    var removing by mutableStateOf<String?>(null)
        private set
    val busy get() = held != null || stretched != null

    private fun layout() = customization.layout ?: ControlLayouts.of(pages.filter { it.items.isNotEmpty() })

    private fun spot(layout: List<ControlLayoutPage>, key: String) = layout.firstNotNullOfOrNull { p -> p.spots.firstOrNull { it.key == key } }

    private fun known(layout: List<ControlLayoutPage>, page: String) = if (layout.any { it.id == page }) layout else layout + ControlLayoutPage(page, emptyList())

    private fun push(layout: List<ControlLayoutPage>, page: String, spot: ControlSpot): List<ControlLayoutPage> = put(layout, page, spot) ?: known(layout, page).flatMap { p ->
        if (p.id != page) listOf(p) else {
            val (stay, go) = ControlArrangement.spill(p.spots, spot)
            val id = generateSequence(1) { it + 1 }.map { "+$it" }.first { id -> layout.none { it.id == id } }
            listOf(p.copy(spots = stay), ControlLayoutPage(id, go))
        }
    }

    private fun put(layout: List<ControlLayoutPage>, page: String, spot: ControlSpot): List<ControlLayoutPage>? {
        val known = known(layout, page)
        return known.map { p ->
            if (p.id == page) p.copy(spots = ControlArrangement.put(p.spots, spot) ?: return null)
            else if (p.spots.any { it.key == spot.key }) p.copy(spots = p.spots.filter { it.key != spot.key }) else p
        }
    }

    fun remove(key: String, scope: CoroutineScope) {
        touch()
        if (removing != null) return
        removing = key
        scope.launch {
            delay(ControlEditMotion.REMOVE_MS.toLong())
            customization.show(layout().map { p -> p.copy(spots = p.spots.filter { it.key != key }) })
            customization.keep()
            removing = null
        }
    }

    var gallery: Boolean
        get() = customization.isGalleryOpen
        set(value) { customization.isGalleryOpen = value }

    fun shown(): Set<String> = layout().flatMapTo(HashSet()) { p -> p.spots.map { it.control } }

    fun add(item: ControlItem, state: ControlCenterState) {
        gallery = false
        val layout = layout()
        val (columns, rows) = item.sizes.first()
        val here = state.pull.at.coerceIn(pages.indices)
        val keys = layout.flatMapTo(HashSet()) { p -> p.spots.map { it.key } }
        for (i in (here..pages.lastIndex) + (0 until here)) {
            val place = ControlArrangement.free(layout.firstOrNull { it.id == pages[i].id }?.spots.orEmpty(), columns, rows) ?: continue
            val spot = generateSequence(0) { it + 1 }.map { ControlSpot(item.id, place, it) }.first { it.key !in keys }
            customization.show(put(layout, pages[i].id, spot) ?: continue)
            customization.keep()
            if (i != here) state.turnTo(i)
            return
        }
    }

    fun step(page: String, key: String, x: Int, y: Int, size: Pair<Int, Int>? = null): Boolean {
        touch()
        val layout = layout()
        val spot = spot(layout, key) ?: return false
        val place = spot.place.let { it.copy(column = it.column + x, row = it.row + y, columns = size?.first ?: it.columns, rows = size?.second ?: it.rows) }
        if (ControlArrangement.inside(place) == spot.place) return false
        customization.show(put(layout, page, spot.copy(place = place)) ?: if (size != null) push(layout, page, spot.copy(place = place)) else return false)
        customization.keep()
        return true
    }

    @Composable
    fun Run(state: ControlCenterState) {
        val on = active
        val context = LocalContext.current
        if (on) LaunchedEffect(Unit) {
            touch()
            val wait = context.getSystemService(AccessibilityManager::class.java)?.getRecommendedTimeoutMillis(ControlEditMotion.ENDS_AFTER_MS, AccessibilityManager.FLAG_CONTENT_CONTROLS) ?: ControlEditMotion.ENDS_AFTER_MS
            while (true) {
                if (busy || gallery) touch()
                val left = touched + wait - SystemClock.uptimeMillis()
                if (left <= 0) { customization.isEditing = false; break }
                delay(left.coerceIn(50L, 5_000L))
            }
        }
        if (moving) LaunchedEffect(Unit) {
            animate(0f, ControlEditMotion.PULSE, animationSpec = infiniteRepeatable(tween(700, easing = ControlEditMotion.ease), RepeatMode.Reverse)) { v, _ -> pulse = v }
        }
        LaunchedEffect(on) {
            coroutineScope {
                launch { plainness.animateTo(if (on) 1f else 0f, ControlEditMotion.plain) }
                launch { if (on) delay(ControlEditMotion.RISE_AFTER_MS); risen.animateTo(if (on) 1f else 0f, if (on) ControlEditMotion.rise else ControlEditMotion.sink) }
                launch { headerShown.animateTo(if (on) 0f else 1f, ControlEditMotion.header) }
                if (!on) {
                    gallery = false
                    val shown = pages.getOrNull(state.pull.at)?.id
                    val old = customization.layout
                    customization.tidy()
                    val left = customization.layout
                    val at = left?.indexOfFirst { it.id == shown }?.takeIf { it >= 0 } ?: state.pull.at
                    val last = (left ?: old)?.size?.minus(1) ?: (pages.count { it.items.isNotEmpty() } - 1)
                    if (state.pull.at != minOf(at, last)) state.turnTo(minOf(at, last).coerceAtLeast(0))
                }
            }
        }
    }

    private fun frame(page: ControlPage, i: Int) = ControlGrid.frame(page.places[i]).translate(origin)
    private fun minusAt(f: Rect) = f.topLeft + ControlBadges.minus(f.size).center
    private fun handleAt(f: Rect) = f.bottomRight - Offset(8f, 8f)

    suspend fun PointerInputScope.touches(state: ControlCenterState, scope: CoroutineScope, onSize: () -> Unit) = awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!active) return@awaitEachGesture
        fun pt(p: Offset) = p / density
        val start = pt(down.position)
        val page = pages.getOrNull(state.pull.at) ?: return@awaitEachGesture
        val frames = page.items.indices.map { frame(page, it) }
        val minus = frames.indices.minByOrNull { (minusAt(frames[it]) - start).getDistance() }?.takeIf { (minusAt(frames[it]) - start).getDistance() < BADGE_TOUCH }
        val handle = frames.indices.filter { page.items[it].sizes.size > 1 }.minByOrNull { (handleAt(frames[it]) - start).getDistance() }
            ?.takeIf { (handleAt(frames[it]) - start).getDistance() < BADGE_TOUCH }
        val on = frames.indices.firstOrNull { frames[it].contains(start) }

        suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.settles(slop: Float, millis: Long): Boolean? = withTimeoutOrNull(millis) {
            while (true) {
                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                if (c.isConsumed || (c.position - down.position).getDistance() > slop * density) return@withTimeoutOrNull false
                if (!c.pressed) { c.consume(); return@withTimeoutOrNull true }
            }
            @Suppress("UNREACHABLE_CODE") false
        }

        if (handle != null && (minus == null || (handleAt(frames[handle]) - start).getDistance() < (minusAt(frames[minus]) - start).getDistance())) {
            down.consume()
            stretch(page.id, page.items[handle], frames[handle], down.id, start, scope, onSize)
            return@awaitEachGesture
        }
        if (minus != null) {
            if (settles(CONTROL_PAN_SLOP, Long.MAX_VALUE / 4) == true) remove(page.items[minus].id, scope)
            return@awaitEachGesture
        }
        if (on == null) {
            if (settles(CONTROL_PAN_SLOP, Long.MAX_VALUE / 4) == true) customization.isEditing = false
            return@awaitEachGesture
        }
        if (settles(CONTROL_PAN_SLOP, ControlEditMotion.LIFT_AFTER_MS) != null) return@awaitEachGesture

        val before = layout()
        val spot = spot(before, page.items[on].id) ?: return@awaitEachGesture
        val h = Held(spot.key, frames[on].size, frames[on].topLeft, start - frames[on].topLeft)
        held = h
        scope.launch { h.scale.animateTo(ControlEditMotion.LIFTED, ControlEditMotion.lift) }
        var last: ControlGrid.Place? = null
        var lastPage = -1
        fun aim(rested: Boolean) {
            val cell = (h.at - origin) / ControlGrid.STEP
            val place = ControlArrangement.inside(spot.place.copy(column = cell.x.roundToInt(), row = cell.y.roundToInt()))
            val at = state.pull.at
            if (place == last && at == lastPage) return
            val next = put(before, pages.getOrNull(at)?.id ?: return, spot.copy(place = place)) ?: return
            fun others(l: List<ControlLayoutPage>) = l.flatMapTo(HashSet()) { p -> p.spots.mapNotNull { s -> if (s.key == spot.key) null else p.id to s } }
            if (!rested && others(next) != others(before)) return
            last = place; lastPage = at
            if (next != customization.layout) customization.show(next)
        }
        var finger = start; var rested = start; var since = SystemClock.uptimeMillis(); var aimed = false; var edge = 0; var edgeSince = since
        while (true) {
            val c = withTimeoutOrNull(50) { awaitPointerEvent().changes.firstOrNull { it.id == down.id } }
            val now = SystemClock.uptimeMillis()
            if (c != null) {
                c.consume()
                if (!c.pressed) break
                finger = pt(c.position); h.follow(finger)
                if (!h.carried && (finger - start).getDistance() > CONTROL_PAN_SLOP) h.carried = true
                if (h.carried && edge == 0) aim(rested = false)
                if ((finger - rested).getDistance() > ControlEditMotion.REST_REACH) { rested = finger; since = now; aimed = false }
            }
            if (!aimed && now - since >= ControlEditMotion.REST_MS) { if (h.carried) aim(rested = true); aimed = true }
            val side = when { finger.y < ControlEditMotion.TURN_REACH -> -1; finger.y > height - ControlEditMotion.TURN_REACH -> 1; else -> 0 }
            if (side != edge) { edge = side; edgeSince = now }
            if (side != 0 && now - edgeSince >= ControlEditMotion.TURN_AFTER_MS && state.pull.at + side in pages.indices &&
                (side < 0 || pages[state.pull.at].items.any { it.id != h.key })) {
                state.turnTo(state.pull.at + side); edgeSince = now; since = now; aimed = false
            }
        }
        if (h.carried) aim(rested = true)
        customization.keep()
        val to = (last?.let { ControlGrid.frame(it) } ?: ControlGrid.frame(spot.place)).translate(origin).topLeft
        h.landing = true
        scope.launch {
            coroutineScope {
                launch { h.scale.animateTo(1f, ControlEditMotion.move()) }
                launch { animate(Offset.VectorConverter, h.at, to, animationSpec = ControlEditMotion.move()) { v, _ -> h.at = v } }
            }
            if (held === h) held = null
        }
    }

    private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.stretch(page: String, item: ControlItem, f: Rect, id: androidx.compose.ui.input.pointer.PointerId, start: Offset,
        scope: CoroutineScope, onSize: () -> Unit) {
        val before = layout()
        val spot = spot(before, item.id) ?: return
        val sizes = item.sizes.associateWith { (w, h) -> ControlGrid.frame(ControlGrid.Place(0, 0, w, h)).size }
        val least = Size(sizes.values.minOf { it.width }, sizes.values.minOf { it.height }); val most = Size(sizes.values.maxOf { it.width }, sizes.values.maxOf { it.height })
        var cells = item.cells
        var currentPlace = spot.place
        val grabOffset = f.bottomRight - start
        val s = Stretched(item.id, f.size)
        stretched = s
        val grown = marks(item.id).grown
        scope.launch { grown.animateTo(1f, ControlEditMotion.grab) }
        try {
            while (true) {
                val c = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: break
                c.consume()
                if (!c.pressed) break
                val finger = c.position / density
                if (!s.pulled) { if ((finger - start).getDistance() < 3f) continue; s.pulled = true }
                val tileOrigin = ControlGrid.frame(currentPlace).translate(origin).topLeft
                val w = finger.x + grabOffset.x - tileOrigin.x; val h = finger.y + grabOffset.y - tileOrigin.y
                s.glass = Size(ControlStretch.glass(w, least.width, most.width), ControlStretch.glass(h, least.height, most.height))
                s.border = Size(ControlStretch.border(w, least.width, most.width), ControlStretch.border(h, least.height, most.height))
                val near = sizes.minBy { (_, size) -> ControlStretch.distance(w, h, size.width, size.height) }.key
                if (near == cells) continue
                cells = near
                val next = push(before, page, spot.copy(place = spot.place.copy(columns = near.first, rows = near.second)))
                currentPlace = spot(next, item.id)?.place ?: currentPlace
                customization.show(next)
                onSize()
            }
        } finally {
            if (s.pulled) customization.keep()
            stretched = null
            scope.launch { grown.animateTo(0f, ControlEditMotion.letGo) }
        }
    }

    private companion object {
        const val BADGE_TOUCH = 22f
    }
}

@Composable
private fun rememberComing(on: Boolean, spec: AnimationSpec<Float>): Animatable<Float, *> {
    val v = remember { Animatable(0f) }
    LaunchedEffect(on) { v.animateTo(if (on) 1f else 0f, spec) }
    return v
}

@Composable
internal fun ControlEmptyCells(page: ControlPage, editing: ControlEditing, origin: Offset) {
    val taken = HashSet<Int>()
    page.places.forEach { p -> for (x in 0 until p.columns) for (y in 0 until p.rows) taken += (p.row + y) * ControlGrid.COLUMNS + p.column + x }
    val shown = List(ControlGrid.ROWS * ControlGrid.COLUMNS) { rememberComing(editing.active && it !in taken, tween(200, easing = ControlEditMotion.ease)) }
    Canvas(Modifier.fillMaxSize().graphicsLayer {}) {
        shown.forEachIndexed { i, a ->
            val f = ControlGrid.frame(ControlGrid.Place(i % ControlGrid.COLUMNS, i / ControlGrid.COLUMNS, 1, 1)).translate(origin)
            if (a.value > 0f) drawCircle(Color.White.copy(alpha = 0.05f * a.value.coerceIn(0f, 1f)), f.width / 2 * density, f.center * density, blendMode = BlendMode.Plus)
        }
    }
}

@Stable
internal class ControlTileFrame(start: Rect) {
    private var place: Animatable<Offset, *>? = null
    private var extent: Animatable<Size, *>? = null
    private var around: Animatable<Size, *>? = null
    private var target by mutableStateOf(start)
    private var moving by mutableStateOf(false)
    val topLeft get() = if (moving) place?.value ?: target.topLeft else target.topLeft
    val size get() = if (moving) extent?.value ?: target.size else target.size
    val border get() = if (moving) around?.value ?: target.size else target.size

    private fun ensurePlace(): Animatable<Offset, *> =
        place ?: Animatable(target.topLeft, Offset.VectorConverter).also { place = it }
    private fun ensureExtent(): Animatable<Size, *> =
        extent ?: Animatable(target.size, Size.VectorConverter).also { extent = it }
    private fun ensureAround(): Animatable<Size, *> =
        around ?: Animatable(target.size, Size.VectorConverter).also { around = it }

    @Composable
    fun Run(frame: Rect, editing: ControlEditing, key: String, still: Boolean) {
        val active = editing.moving
        val pulled = if (active) editing.stretched?.takeIf { it.key == key && it.pulled } else null
        if (!active && !still) {
            target = frame
            moving = false
            return
        }
        val p = ensurePlace()
        val e = ensureExtent()
        val a = ensureAround()
        target = frame
        moving = active
        LaunchedEffect(frame.topLeft, still, active) { if (active && !still) p.animateTo(frame.topLeft, ControlEditMotion.move()) else p.snapTo(frame.topLeft) }
        LaunchedEffect(frame.size, pulled, still, active) {
            when {
                pulled != null -> coroutineScope {
                    launch { snapshotFlow { pulled.glass }.collect { to -> this@coroutineScope.launch { e.animateTo(to, ControlEditMotion.follow) } } }
                    launch { snapshotFlow { pulled.border }.collect { to -> this@coroutineScope.launch { a.animateTo(to, ControlEditMotion.followBorder) } } }
                }
                active && !still -> coroutineScope {
                    launch { e.animateTo(frame.size, ControlEditMotion.move()) }
                    launch { a.animateTo(frame.size, ControlEditMotion.move()) }
                }
                else -> { e.snapTo(frame.size); a.snapTo(frame.size) }
            }
        }
    }
}

@Stable
internal class ControlMarks {
    val border = Animatable(0f)
    val minus = Animatable(0f)
    val handle = Animatable(0f)
    val grown = Animatable(0f)

    @Composable
    fun Run(editing: ControlEditing, key: String, index: Int) {
        val on = editing.active
        val held = editing.held?.takeIf { it.key == key }
        val away = held?.let { it.carried && !it.landing } == true
        val landing = held?.landing == true
        val pulled = editing.stretched?.let { it.key == key && it.pulled } == true
        LaunchedEffect(on, away) { when {
            on && !away && landing -> border.snapTo(1f)
            on && !away -> border.animateTo(1f, tween(300, easing = ControlEditMotion.ease))
            else -> border.animateTo(0f, if (away) ControlEditMotion.leave else tween(300, easing = ControlEditMotion.ease))
        } }
        @Composable
        fun come(mark: Animatable<Float, *>, shown: Boolean) = LaunchedEffect(shown) {
            if (shown && on && !landing && border.value == 0f) delay(70L + 5L * index)
            mark.animateTo(if (shown) 1f else 0f, if (away) ControlEditMotion.leave else ControlEditMotion.badge)
        }
        come(minus, on && !editing.carrying && !editing.stretching)
        come(handle, on && !editing.carrying && (!editing.stretching || pulled))
    }
}

private operator fun Size.plus(o: Size) = Size(width + o.width, height + o.height)

internal class ControlShape {
    private var key: Triple<Size, Size, Float>? = null
    private var path = Path()
    fun of(a: Size, b: Size, k: Float, make: () -> Path): Path {
        val now = Triple(a, b, k)
        if (now != key) { path = make(); key = now }
        return path
    }
}

@Composable
internal fun ControlEditBadges(item: ControlItem, page: ControlPage?, editing: ControlEditing, size: Size, border: Size) {
    val marks = editing.marks(item.id)
    val ring = remember { ControlShape() }
    val glow = rememberGraphicsLayer()
    val drawn = remember { arrayOfNulls<Path>(1) }
    Canvas(Modifier.fillMaxSize().graphicsLayer {}) {
        val pulled = editing.stretched?.let { it.key == item.id && it.pulled } == true
        val a = (ControlEditMotion.BORDER + if (pulled) 0f else editing.pulse) * marks.border.value.coerceIn(0f, 1f)
        if (a > 0f) {
            val k = density; val w = 3f * k
            val path = ring.of(border, size, k) {
                val o = (ControlGrid.radius(border.width, border.height) + 3f) * k; val i = ControlGrid.radius(size.width, size.height) * k
                Path.combine(PathOperation.Difference, continuousRectPath(border * k + Size(2 * w, 2 * w), o, o).apply { translate(Offset(-w, -w)) },
                    continuousRectPath(Size(size.width * k - 1f, size.height * k - 1f), i, i).apply { translate(Offset(0.5f, 0.5f)) })
            }
            if (editing.stretching) { drawn[0] = null; drawPath(path, Color.White.copy(alpha = a), blendMode = BlendMode.Plus) } else {
                if (drawn[0] !== path) {
                    glow.compositingStrategy = CompositingStrategy.Offscreen; glow.blendMode = BlendMode.Plus
                    glow.record(Density(k, fontScale), layoutDirection, IntSize(ceil(border.width * k + 2 * w).toInt() + 2, ceil(border.height * k + 2 * w).toInt() + 2)) { translate(w + 1f, w + 1f) { drawPath(path, Color.White) } }
                    drawn[0] = path
                }
                glow.alpha = a
                translate(-w - 1f, -w - 1f) { drawLayer(glow) }
            }
        }
    }
    val badges = LocalControlBadges.current ?: rememberControlBadges()
    val m = ControlBadges.minus(size)
    Canvas(Modifier.offset(m.left.dp, m.top.dp).requiredSize(m.width.dp).graphicsLayer { val v = marks.minus.value; val s = 0.01f + 0.99f * v; scaleX = s; scaleY = s; alpha = if (v <= 0.005f) 0f else 1f }) { with(badges) { drawMinus() } }
    if (item.sizes.size > 1) {
        val h = ControlBadges.HANDLE
        Canvas(Modifier.offset((size.width + ControlBadges.HANDLE_OUT - h).dp, (size.height + ControlBadges.HANDLE_OUT - h).dp).requiredSize(h.dp).graphicsLayer {
            val p = marks.handle.value; scaleX = (0.1f + 0.9f * p) * (1f + 0.2f * marks.grown.value); scaleY = scaleX; translationX = 8f * (1f - p) * density; translationY = translationX; alpha = p.coerceIn(0f, 1f)
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
        }) { with(badges) { drawHandle(light = 0.1f * marks.grown.value.coerceIn(0f, 1f)) } }
    }
    if (editing.active && page != null) {
        val names = listOf(R.string.blazeui_control_up, R.string.blazeui_control_down, R.string.blazeui_control_left, R.string.blazeui_control_right).map { stringResource(it) }
        val remove = stringResource(R.string.blazeui_control_remove); val resize = stringResource(R.string.blazeui_control_resize)
        val cells = stringResource(R.string.blazeui_control_cells, item.cells.first, item.cells.second)
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        Box(Modifier.fillMaxSize().semantics {
            contentDescription = item.title; stateDescription = cells
            customActions = listOf(CustomAccessibilityAction(remove) { editing.remove(item.id, scope); true }) +
                names.zip(listOf(0 to -1, 0 to 1, -1 to 0, 1 to 0)) { name, (x, y) -> CustomAccessibilityAction(name) { editing.step(page.id, item.id, x, y) } } +
                if (item.sizes.size < 2) emptyList() else listOf(CustomAccessibilityAction(resize) {
                    editing.step(page.id, item.id, 0, 0, item.sizes[(item.sizes.indexOf(item.cells) + 1) % item.sizes.size]) })
        })
    }
}

internal class ControlBadges(private val minus: Picture, private val handles: Picture) {
    class Picture(val veil: GraphicsLayer, val light: GraphicsLayer) {
        private var made = Size.Unspecified
        fun DrawScope.show(veils: DrawScope.() -> Unit, lights: DrawScope.() -> Unit) {
            val o = MARGIN * density
            if (size != made) {
                val whole = IntSize(ceil(size.width + 2 * o).toInt(), ceil(size.height + 2 * o).toInt())
                veil.compositingStrategy = CompositingStrategy.Offscreen; light.compositingStrategy = CompositingStrategy.Offscreen; light.blendMode = BlendMode.Plus
                val own = size
                veil.record(this, layoutDirection, whole) { inset(o, o, this.size.width - o - own.width, this.size.height - o - own.height) { veils() } }
                light.record(this, layoutDirection, whole) { inset(o, o, this.size.width - o - own.width, this.size.height - o - own.height) { lights() } }
                made = size
            }
            translate(-o, -o) { drawLayer(veil); drawLayer(light) }
        }
    }
    private var handle: Path? = null

    fun DrawScope.drawMinus() {
        fun DrawScope.shape() = Path().apply { addOval(Rect(Offset.Zero, size)) }
        with(minus) { show({ veil(shape()) }, {
            shine(shape())
            val r = size.minDimension / 2; val w = 12.6f * density; val h = 1.9f * density
            drawRoundRect(Color.White, Offset(r - w / 2, r - h / 2), Size(w, h), CornerRadius(h / 2))
        }) }
    }

    fun DrawScope.drawHandle(light: Float) {
        val shape = handle ?: run {
            val w = 12.7f * density; val r = size.width - w
            val line = android.graphics.Path().apply { arcTo(android.graphics.RectF(w / 2 - r, w / 2 - r, w / 2 + r, w / 2 + r), 0f, 90f, true) }
            val out = android.graphics.Path()
            android.graphics.Paint().apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = w; strokeCap = android.graphics.Paint.Cap.ROUND }.getFillPath(line, out)
            out.op(android.graphics.Path(), android.graphics.Path.Op.UNION)
            out.asComposePath().also { handle = it }
        }
        with(handles) { show({ veil(shape) }, { shine(shape) }) }
        if (light > 0f) drawPath(shape, Color.White.copy(alpha = light), blendMode = BlendMode.Plus)
    }

    private fun DrawScope.veil(shape: Path) {
        drawPath(shape, Color(0.789f, 0.789f, 0.789f, 0.19f))
        val h = size.height
        drawPath(shape, Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 0.4f to Color.Black.copy(alpha = 0.75f), 0.75f to Color.Black.copy(alpha = 0.5f), 1f to Color.Black.copy(alpha = 0.1f), startY = 0f, endY = h), style = Stroke(0.6f * density))
    }

    private fun DrawScope.shine(shape: Path) {
        val h = size.height
        clipPath(shape) {
            drawPath(shape, Brush.verticalGradient(0f to Color.White.copy(alpha = 0.25f), 0.3f to Color.White.copy(alpha = 0.06f), 0.7f to Color.White.copy(alpha = 0.06f), 1f to Color.White.copy(alpha = 0.35f), startY = 0f, endY = h), style = Stroke(1.8f * density), blendMode = BlendMode.Plus)
        }
    }

    companion object {
        const val HANDLE = 31f
        private const val MARGIN = 1f
        const val HANDLE_OUT = 5.4f
        fun minus(size: Size): Rect = (if (minOf(size.width, size.height) < ControlGrid.CELL * 1.5f) 5.07f else 6.14f).let { Rect(Offset(-it, -it), Size(26f, 26f)) }
    }
}

internal val LocalControlBadges = androidx.compose.runtime.staticCompositionLocalOf<ControlBadges?> { null }

@Composable
internal fun rememberControlBadges(): ControlBadges {
    val layers = List(4) { rememberGraphicsLayer() }
    return remember { ControlBadges(ControlBadges.Picture(layers[0], layers[1]), ControlBadges.Picture(layers[2], layers[3])) }
}

internal object ControlPageDots {
    private fun dot(name: String, filled: Boolean) = BlazeSymbol(ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = if (filled) SolidColor(Color.Black) else null, stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
            moveTo(18f, 12f); arcTo(6f, 6f, 0f, true, true, 6f, 12f); arcTo(6f, 6f, 0f, true, true, 18f, 12f); close()
        }
    }.build())
    val empty = dot("page.empty", false)
    val filled = dot("page.filled", true)
}
