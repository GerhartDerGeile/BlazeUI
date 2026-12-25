package io.github.gerhartdergeile.blazeui

import android.view.RoundedCorner
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import android.os.SystemClock
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlin.math.hypot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val AutomaticNavigationTopInsets: WindowInsets = WindowInsets(0, 0, 0, 0)

internal fun remainingNavigationTopPx(systemTopPx: Int, consumedTopPx: Int): Int =
    (systemTopPx - consumedTopPx).coerceAtLeast(0)

private class ConsumedNavigationInsets {
    var value by mutableStateOf<WindowInsets>(AutomaticNavigationTopInsets)

    val update: (WindowInsets) -> Unit = { value = it }

    @Composable
    fun remainingTopPx(system: WindowInsets): Int {
        val density = LocalDensity.current
        val top by remember(this, system, density) {
            derivedStateOf { remainingNavigationTopPx(system.getTop(density), value.getTop(density)) }
        }
        return top
    }
}

private val LocalConsumedNavigationInsets = compositionLocalOf<ConsumedNavigationInsets?> { null }

@OptIn(ExperimentalLayoutApi::class)
private fun Modifier.trackConsumedNavigationInsets(
    consumed: ConsumedNavigationInsets, system: WindowInsets, composedTopPx: Int,
): Modifier = onConsumedWindowInsetsChanged(consumed.update).layout { measurable, constraints ->
    val lift = composedTopPx - remainingNavigationTopPx(system.getTop(this), consumed.value.getTop(this))
    if (lift == 0 || !constraints.hasBoundedHeight) {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    } else {
        val height = (constraints.maxHeight + lift).coerceAtLeast(0)
        val placeable = measurable.measure(constraints.copy(minHeight = minOf(constraints.minHeight, height), maxHeight = height))
        layout(placeable.width, (placeable.height - lift).coerceIn(constraints.minHeight, constraints.maxHeight)) {
            placeable.place(0, -lift)
        }
    }
}

/** Defaults of [BlazeNavigationStack]. */
object BlazeNavigationStackDefaults {
    /** Room above the bar: the status bar or the display cutout. */
    @OptIn(ExperimentalLayoutApi::class)
    val windowInsets: WindowInsets
        @Composable get() = WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top)

    /** What a navigation stack shows behind its content unless told otherwise: the iOS `systemBackground`. */
    @Composable
    fun ContainerBackground() {
        if (LocalGlassSheetViewport.current != null) return
        Box(Modifier.fillMaxSize().background(if (isBlazeDark()) Color.Black else Color.White))
    }
}

/** SwiftUI `NavigationBarItem.TitleDisplayMode`: inline or large collapsing title. */
enum class BlazeNavigationBarTitleDisplayMode {
    /**
     * `.automatic`, the default as in SwiftUI: the root page of a [BlazeNavigationStack] shows the [Large] title, a
     * page pushed onto it takes the mode of the page below it.
     */
    Automatic,
    /** `.inline`: 17 pt title inside the navigation bar. */
    Inline,
    /** `.large`: 34 pt bold title below the navigation bar that collapses into the inline title on scroll. */
    Large,
}

/**
 * Navigation back stack, like SwiftUI's `NavigationPath`. Append routes to push pages onto a [BlazeNavigationStack]
 * and call [removeLast] to pop.
 */
@Stable
class BlazeNavigationPath<T> internal constructor(initial: List<T> = emptyList()) {
    private val stack = mutableStateListOf<T>().apply { addAll(initial) }
    val items: List<T> get() = stack
    val count: Int get() = stack.size
    val isEmpty: Boolean get() = stack.isEmpty()

    /** Pushes [value] onto the top of the navigation stack. */
    fun append(value: T) { stack.add(value) }

    /** Pops up to [count] pages from the top of the stack. */
    fun removeLast(count: Int = 1) {
        repeat(count.coerceAtMost(stack.size)) { stack.removeAt(stack.lastIndex) }
    }

    /** Pops back to the root page. */
    fun clear() { stack.clear() }
}

internal val LocalGlassNavigationPush = compositionLocalOf<((Any?) -> Unit)?> { null }

internal class PickerPageRequest(
    val title: String,
    private val currentOptions: () -> List<Any?>,
    private val currentSelection: () -> Any?,
    val accent: androidx.compose.ui.graphics.Color,
    val label: (Any?) -> String,
    private val onChoose: (Any?) -> Unit,
) {
    private val options: List<Any?> get() = currentOptions()
    val selectedIndex: Int get() = options.indexOf(currentSelection())

    private val rowKeys = mutableMapOf<Pair<Any?, Int>, Int>()

    fun rows(): List<PickerPageRow> {
        val occurrences = mutableMapOf<Any?, Int>()
        return options.map { option ->
            val occurrence = occurrences[option] ?: 0
            occurrences[option] = occurrence + 1
            val key = rowKeys.getOrPut(option to occurrence) { rowKeys.size }
            PickerPageRow(key, option, occurrence)
        }
    }

    fun choose(row: PickerPageRow): Boolean {
        val current = options.asSequence().withIndex().filter { it.value == row.option }
            .drop(row.occurrence).firstOrNull() ?: return false
        onChoose(current.value)
        return true
    }
}

internal data class PickerPageRow(val key: Int, val option: Any?, val occurrence: Int)

internal fun <T> pickerPageRequest(title: String, selection: T, options: List<T>, label: (T) -> String,
    accent: androidx.compose.ui.graphics.Color, onChoose: (T) -> Unit): PickerPageRequest =
    livePickerPageRequest(title, { selection }, { options }, label, accent, onChoose)

@Suppress("UNCHECKED_CAST")
internal fun <T> livePickerPageRequest(title: String, selection: () -> T, options: () -> List<T>, label: (T) -> String,
    accent: androidx.compose.ui.graphics.Color, onChoose: (T) -> Unit): PickerPageRequest =
    PickerPageRequest(title, options, selection, accent, { label(it as T) }, { onChoose(it as T) })

internal val LocalPickerPagePush = compositionLocalOf<((PickerPageRequest) -> Unit)?> { null }

/**
 * SwiftUI's `DismissAction`, read as `@Environment(\.dismiss)`: closes what presents the caller. On a page pushed onto
 * a [BlazeNavigationStack] it goes back one page, in a [BlazeSheet] it closes the sheet; elsewhere it does nothing, as
 * in SwiftUI. Read it with `val dismiss = LocalBlazeDismissAction.current` and call `dismiss`.
 */
fun interface BlazeDismissAction {
    operator fun invoke()
}

/** The [BlazeDismissAction] of the page or sheet around the caller (SwiftUI `@Environment(\.dismiss)`). */
val LocalBlazeDismissAction = compositionLocalOf { BlazeDismissAction { } }

/**
 * Remembers a [BlazeNavigationPath] for multi-page [BlazeNavigationStack] navigation.
 *
 * Values that Compose can save survive switching tabs. A transient non-saveable route, such as a picker closure, is not
 * resurrected, nor are pages above it.
 */
@Composable
fun <T> rememberBlazeNavigationPath(initial: List<T> = emptyList()): BlazeNavigationPath<T> =
    rememberSaveable(saver = blazeNavigationPathSaver<T>()) { BlazeNavigationPath(initial) }

internal fun <T> blazeNavigationPathSaver(): Saver<BlazeNavigationPath<T>, ArrayList<T>> = Saver(
    save = { path -> ArrayList(path.items.takeWhile { route -> route == null || canBeSaved(route) }) },
    restore = { BlazeNavigationPath(it) },
)

internal const val LARGE_TITLE_HEIGHT = 52f
internal const val LARGE_SUBTITLE_HEIGHT = 19.333f
private const val LARGE_TITLE_TOP = 3.667f
private const val LARGE_TITLE_SUBTITLE_SHIFT = 3f
private const val LARGE_SUBTITLE_OFFSET = 38.333f
internal const val COMPACT_NAVIGATION_BAR_TOP = 24f

internal const val TOOLBAR_MINIMIZE_DISTANCE_DP = 64f
internal const val TOOLBAR_RESTORE_DISTANCE_DP = 24f
internal const val TOOLBAR_SCROLL_EDGE_EPSILON_DP = 0.5f

internal const val LARGE_TITLE_FADE_MS = 200

internal const val TITLE_TRANSITION_MAX_SCROLL_VELOCITY = 2000f
internal const val TITLE_TRANSITION_BOUNCE_FACTOR = 0.4f
internal const val TITLE_TRANSITION_MIN_DURATION_FACTOR = 0.5f
internal const val TITLE_TRANSITION_MAX_DURATION_FACTOR = 1f
internal const val TITLE_TRANSITION_FAST_DURATION = 0.45f
internal const val TITLE_TRANSITION_SLOW_DURATION = 0.7f

internal fun swiftUISpring(duration: Float, bounce: Float): SpringSpec<Float> =
    spring(1f - bounce, (2f * Math.PI.toFloat() / duration).let { it * it }, 0.001f)

internal fun inlineTitleSprings(show: Boolean, velocityPtPerS: Float): Pair<SpringSpec<Float>, SpringSpec<Float>> {
    val s = (abs(velocityPtPerS) / TITLE_TRANSITION_MAX_SCROLL_VELOCITY).coerceAtMost(1f)
    val bounce = s * TITLE_TRANSITION_BOUNCE_FACTOR
    val factor = TITLE_TRANSITION_MAX_DURATION_FACTOR + (TITLE_TRANSITION_MIN_DURATION_FACTOR - TITLE_TRANSITION_MAX_DURATION_FACTOR) * s
    val fast = swiftUISpring(TITLE_TRANSITION_FAST_DURATION * factor, bounce)
    val slow = swiftUISpring(TITLE_TRANSITION_SLOW_DURATION * factor, bounce)
    return if (show) fast to slow else slow to fast
}

internal class InlineTitleVelocity {
    private val times = LongArray(8)
    private val offsets = FloatArray(8)
    private var count = 0
    var ptPerSecond = 0f
        private set
    var lastHidePtPerSecond = 0f

    fun sample(offsetDp: Float, nanos: Long) {
        System.arraycopy(times, 0, times, 1, times.size - 1)
        System.arraycopy(offsets, 0, offsets, 1, offsets.size - 1)
        times[0] = nanos; offsets[0] = offsetDp
        if (count < times.size) count++
        var i = 1
        while (i < count - 1 && nanos - times[i] < 50_000_000L) i++
        ptPerSecond = if (i < count && nanos > times[i]) (offsetDp - offsets[i]) / ((nanos - times[i]) / 1e9f) else 0f
    }
}

internal fun largeTitleCollapseProgress(scrollOffsetDp: Float, headerHeight: Float = LARGE_TITLE_HEIGHT): Float =
    (scrollOffsetDp / headerHeight).coerceIn(0f, 1f)

internal fun minimizationTargetsNavigationBar(bars: Set<BlazeToolbarPlacement>, hasBottomBar: Boolean): Boolean =
    BlazeToolbarPlacement.NavigationBar in bars || (BlazeToolbarPlacement.Automatic in bars && !hasBottomBar)

internal fun minimizationTargetsBottomBar(bars: Set<BlazeToolbarPlacement>, hasBottomBar: Boolean): Boolean =
    hasBottomBar && (BlazeToolbarPlacement.BottomBar in bars || BlazeToolbarPlacement.Automatic in bars)

internal class ToolbarMinimizationController {
    var minimized: Boolean = false
        private set
    private var travelDp: Float = 0f
    private var lastOffsetDp: Float? = null

    fun reset() {
        minimized = false
        travelDp = 0f
        lastOffsetDp = null
    }

    fun update(
        scrollOffsetDp: Float,
        behavior: BlazeToolbarMinimizationBehavior,
        restoration: BlazeToolbarMinimizationRestoration,
    ): Boolean {
        if (behavior == BlazeToolbarMinimizationBehavior.Automatic || behavior == BlazeToolbarMinimizationBehavior.Never) {
            minimized = false
            travelDp = 0f
            lastOffsetDp = scrollOffsetDp
            return false
        }
        val prev = lastOffsetDp
        lastOffsetDp = scrollOffsetDp
        if (prev == null) return minimized
        val delta = scrollOffsetDp - prev
        if (behavior == BlazeToolbarMinimizationBehavior.OnScrollDown && scrollOffsetDp <= TOOLBAR_SCROLL_EDGE_EPSILON_DP) {
            minimized = false
            travelDp = 0f
            return false
        }
        when (behavior) {
            BlazeToolbarMinimizationBehavior.OnScrollDown -> {
                if (!minimized) {
                    if (delta > 0f) {
                        travelDp += delta
                        if (travelDp >= TOOLBAR_MINIMIZE_DISTANCE_DP) {
                            minimized = true
                            travelDp = 0f
                        }
                    } else if (delta < 0f) {
                        travelDp = (travelDp + delta).coerceAtLeast(0f)
                    }
                } else if (restoration == BlazeToolbarMinimizationRestoration.Automatic) {
                    if (delta < 0f) {
                        travelDp += -delta
                        if (travelDp >= TOOLBAR_RESTORE_DISTANCE_DP) {
                            minimized = false
                            travelDp = 0f
                        }
                    } else if (delta > 0f) {
                        travelDp = 0f
                    }
                }
            }
            BlazeToolbarMinimizationBehavior.OnScrollUp -> {
                if (!minimized) {
                    if (delta < 0f) {
                        travelDp += -delta
                        if (travelDp >= TOOLBAR_MINIMIZE_DISTANCE_DP) {
                            minimized = true
                            travelDp = 0f
                        }
                    } else if (delta > 0f) {
                        travelDp = (travelDp - delta).coerceAtLeast(0f)
                    }
                } else {
                    if (delta > 0f) {
                        travelDp += delta
                        if (travelDp >= TOOLBAR_RESTORE_DISTANCE_DP) {
                            minimized = false
                            travelDp = 0f
                        }
                    } else if (delta < 0f) {
                        travelDp = 0f
                    }
                }
            }
            BlazeToolbarMinimizationBehavior.Automatic, BlazeToolbarMinimizationBehavior.Never -> Unit
        }
        return minimized
    }
}

internal fun destinationTitleMode(root: BlazeNavigationBarTitleDisplayMode, destination: BlazeNavigationBarTitleDisplayMode) =
    if (destination == BlazeNavigationBarTitleDisplayMode.Automatic) root else destination

/**
 * Navigation stack with pages, like SwiftUI's `NavigationStack(path) { root }` with `.navigationDestination(for)`: a
 * [BlazeSectionScope.NavigationLink] with a `value` (or [BlazeNavigationPath.append]) pushes the page that
 * [navigationDestination] builds for that value, with the iOS slide, the back button (`<`), swiping back from anywhere
 * and Android's back gesture. [path] is optional, as in SwiftUI; pass one to push and pop in code.
 *
 * Each page carries its own title and buttons, as in SwiftUI ([Modifier.navigationTitle], [Modifier.toolbar],
 * [Modifier.searchable], …), and its lists and scroll views keep clear of the bar by themselves:
 *
 * ```
 * BlazeNavigationStack(navigationDestination = { id: Int -> NoteDetail(id) }) {
 *     BlazeList(Modifier.navigationTitle("Notes")) {
 *         notes.forEach { note -> NavigationLink(value = note.id) { BlazeText(note.title) } }
 *     }
 * }
 *
 * @Composable fun NoteDetail(id: Int) {
 *     Column(Modifier.blazeVerticalScroll(rememberScrollState()).navigationTitle("Note").toolbar { … }) { … }
 * }
 * ```
 */
@Composable
fun <T> BlazeNavigationStack(
    path: BlazeNavigationPath<T> = rememberBlazeNavigationPath(),
    navigationDestination: @Composable (T) -> Unit,
    modifier: Modifier = Modifier,
    windowInsets: WindowInsets = AutomaticNavigationTopInsets,
    containerBackground: (@Composable () -> Unit)? = null,
    destinationTransition: ((T) -> BlazeNavigationTransition)? = null,
    searchToolbarBehavior: BlazeSearchToolbarBehavior = BlazeSearchToolbarBehavior.Automatic,
    titleAlignment: BlazeToolbarTitleAlignment = BlazeToolbarTitleAlignment.Automatic,
    toolbarMinimizationBehavior: BlazeToolbarMinimizationBehavior = BlazeToolbarMinimizationBehavior.Automatic,
    toolbarMinimizationSafeAreaAdjustment: BlazeToolbarMinimizationSafeAreaAdjustment = BlazeToolbarMinimizationSafeAreaAdjustment.Automatic,
    toolbarMinimizationRestoration: BlazeToolbarMinimizationRestoration = BlazeToolbarMinimizationRestoration.Automatic,
    toolbarMinimizationBars: Set<BlazeToolbarPlacement> = setOf(BlazeToolbarPlacement.Automatic),
    root: @Composable () -> Unit,
) {
    val rootItem = remember { GlassNavigationItem() }
    val pageItems = remember { mutableStateMapOf<Int, GlassNavigationItem>().apply { put(0, rootItem) } }
    fun pageItem(depth: Int): GlassNavigationItem =
        pageItems.getOrPut(depth) { if (depth == 0) rootItem else GlassNavigationItem() }
    val consumedInsets = remember { ConsumedNavigationInsets() }
    val scope = rememberCoroutineScope()
    val saved = rememberSaveableStateHolder()
    val slide = remember { Animatable(0f) }
    val zoomDragX = remember { Animatable(0f) }
    val zoomDragY = remember { Animatable(0f) }
    var widthPx by remember { mutableIntStateOf(0) }
    var heightPx by remember { mutableIntStateOf(0) }
    var stackCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val density = LocalDensity.current.density
    var shown by remember { mutableStateOf(path.items.toList()) }
    var exiting by remember { mutableStateOf<T?>(null) }
    var popEndsGesture by remember { mutableStateOf(false) }
    var zoomSourceRect by remember { mutableStateOf<Rect?>(null) }
    val now = path.items.toList()
    val bars = remember { mutableStateMapOf<Int, HostedNavigationBarSpec>() }
    var barTo by remember { mutableIntStateOf(now.size) }
    var barFrom by remember { mutableStateOf<Int?>(null) }
    val barClock = remember { Animatable(GlassTransitionSpecs.TOOLBAR_SETTLE_S) }
    var barJob by remember { mutableStateOf<Job?>(null) }
    fun switchBar(to: Int) {
        if (to == barTo) return
        barFrom = barTo
        barTo = to
        barJob?.cancel()
        barJob = scope.launch {
            barClock.snapTo(0f)
            delay(40L)
            val settle = GlassTransitionSpecs.TOOLBAR_SETTLE_S
            barClock.animateTo(settle, tween((settle * 1000).toInt(), easing = LinearEasing))
            barFrom = null
        }
    }

    val pendingPush = now.size > shown.size
    val leaving = exiting ?: if (now.size < shown.size) shown.last() else null
    val upperDepth = if (leaving != null) now.size + 1 else now.size
    val upperRoute = leaving ?: now.lastOrNull()
    fun zoomFor(depth: Int, route: T?): BlazeNavigationTransition.Zoom? = route?.let {
        (pageItems[depth]?.transition ?: destinationTransition?.invoke(it)) as? BlazeNavigationTransition.Zoom
    }
    val activeZoom = zoomFor(upperDepth, upperRoute)
    val zoomSource = activeZoom?.let { it.namespace.transitionSources[it.sourceID] }
    DisposableEffect(zoomSource) { onDispose { zoomSource?.hidden = false; zoomSource?.visibilityAlpha = 1f } }

    val stackFocus = LocalFocusManager.current
    val stackKeyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(now) {
        val before = shown
        shown = now
        exiting = null
        switchBar(now.size)
        val pushedRoute = if (now.size > before.size) now.last() else null
        val poppedRoute = if (now.size < before.size) before.last() else null
        val pushedZoom = zoomFor(now.size, pushedRoute)
        val poppedZoom = zoomFor(before.size, poppedRoute)
        when {
            popEndsGesture -> {
                popEndsGesture = false
                poppedZoom?.let { it.namespace.transitionSources[it.sourceID]?.let { e -> e.hidden = false; e.visibilityAlpha = 1f } }
                for (d in now.size + 1..before.size) { saved.removeState("page-$d"); pageItems.remove(d) }
                slide.snapTo(0f); zoomDragX.snapTo(0f); zoomDragY.snapTo(0f)
            }
            pushedRoute != null -> {
                zoomDragX.snapTo(0f); zoomDragY.snapTo(0f)
                if (pushedZoom != null) {
                    val src = pushedZoom.namespace.transitionSources[pushedZoom.sourceID]
                    zoomSourceRect = src?.boundsIn(stackCoords)
                    slide.snapTo(1f)
                    slide.animateTo(0f, GlassTransitionSpecs.zoomInSpring)
                } else {
                    slide.snapTo(1f)
                    slide.animateTo(0f, NavigationTransition.slideSpring)
                }
            }
            poppedRoute != null -> {
                exiting = poppedRoute
                stackFocus.clearFocus(force = true)
                stackKeyboard?.hide()
                val src = poppedZoom?.let { it.namespace.transitionSources[it.sourceID] }
                if (poppedZoom != null) {
                    zoomSourceRect = src?.boundsIn(stackCoords) ?: zoomSourceRect
                }
                slide.snapTo(0f); zoomDragX.snapTo(0f); zoomDragY.snapTo(0f)
                try {
                    slide.animateTo(1f, if (poppedZoom != null) GlassTransitionSpecs.zoomOutSpring else NavigationTransition.slideSpring)
                } finally {
                    src?.hidden = false; src?.visibilityAlpha = 1f
                    exiting = null; slide.snapTo(0f); zoomDragX.snapTo(0f); zoomDragY.snapTo(0f)
                    for (d in now.size + 1..before.size) { saved.removeState("page-$d"); pageItems.remove(d) }
                }
            }
        }
    }

    var dragging by remember { mutableStateOf(false) }
    val moving by remember { derivedStateOf {
        NavigationTransition.isMoving(dragging, slide.value, zoomDragX.value, zoomDragY.value)
    } }
    val showLower = upperDepth > 0 && (leaving != null || pendingPush || moving)
    val showLowerNow = rememberUpdatedState(showLower)

    fun finishSwipe(depth: Int, pop: Boolean, velocity: Float) {
        dragging = false
        if (pop) switchBar(depth - 1)
        scope.launch {
            slide.animateTo(if (pop) 1f else 0f, NavigationTransition.releaseSpring, velocity)
            if (pop) { popEndsGesture = true; path.removeLast() }
        }
    }

    val canSwipeSystemBack by rememberUpdatedState(leaving == null && activeZoom == null && upperDepth > 0)
    val swipeDepth by rememberUpdatedState(upperDepth)
    val currentDensity by rememberUpdatedState(density)
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val backCallback = remember {
        object : OnBackPressedCallback(false) {
            val swipe = SystemBackSwipe()
            override fun handleOnBackStarted(backEvent: BackEventCompat) {
                swipe.start(backEvent, canSwipeSystemBack && widthPx > 0 && backEvent.swipeEdge == BackEventCompat.EDGE_LEFT)
                if (swipe.interactive) dragging = true
            }
            override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                val p = swipe.progress(backEvent, widthPx.toFloat()) ?: return
                dragging = true
                scope.launch { slide.animateTo(p, NavigationTransition.trackingSpring) }
            }
            override fun handleOnBackPressed() {
                if (!swipe.interactive) { dragging = false; if (!path.isEmpty) path.removeLast(); return }
                val (pop, v) = swipe.finish(widthPx / currentDensity)
                finishSwipe(swipeDepth, pop, v)
            }
            override fun handleOnBackCancelled() {
                if (!swipe.interactive) { dragging = false; return }
                val (pop, v) = swipe.finish(widthPx / currentDensity)
                finishSwipe(swipeDepth, pop, v)
            }
        }
    }
    SideEffect { backCallback.isEnabled = !path.isEmpty }
    val reselect = LocalTabReselectRequest.current
    val reselectAtStart = remember { reselect }
    LaunchedEffect(reselect) { if (reselect != reselectAtStart && !path.isEmpty) path.clear() }
    DisposableEffect(backDispatcher) {
        backDispatcher?.addCallback(backCallback)
        onDispose { dragging = false; backCallback.remove() }
    }
    val gestureEdgePx by rememberUpdatedState(WindowInsets.systemGestures.getLeft(LocalDensity.current, LayoutDirection.Ltr).toFloat())

    SideEffect {
        if (zoomSource != null) {
            if (showLower) {
                val s = if (pendingPush) 1f else slide.value
                zoomSource.hidden = false
                zoomSource.visibilityAlpha = ((s - 0.55f) / 0.35f).coerceIn(0f, 1f)
            } else {
                zoomSource.hidden = false
                zoomSource.visibilityAlpha = 1f
            }
        }
    }

    @Composable
    fun Page(depth: Int, route: T?) {
        val isTopNow = rememberUpdatedState(depth == now.size && leaving == null)
        val slot = remember(depth) { NavigationBarSlot(depth, bars, showLowerNow, isTopNow) }
        @Suppress("UNCHECKED_CAST")
        val push = remember(path) { { value: Any? -> path.append(value as T) } }
        val outerDismiss = LocalBlazeDismissAction.current
        val dismiss = remember(path, depth, outerDismiss) {
            if (depth == 0) outerDismiss else BlazeDismissAction { if (path.count >= depth) path.removeLast(path.count - depth + 1) }
        }
        val item = pageItem(depth)
        CompositionLocalProvider(LocalNavigationBarSlot provides slot, LocalGlassNavigationPush provides push,
            LocalBlazeDismissAction provides dismiss, LocalStackPageItem provides item,
            LocalConsumedNavigationInsets provides consumedInsets,
            LocalTabReselectRequest provides 0) { saved.SaveableStateProvider("page-$depth") {
            if (route == null || depth == 0) {
                BlazeNavigationStack(
                    windowInsets = windowInsets,
                    containerBackground = containerBackground,
                    searchToolbarBehavior = searchToolbarBehavior,
                    titleAlignment = titleAlignment,
                    toolbarMinimizationBehavior = toolbarMinimizationBehavior,
                    toolbarMinimizationSafeAreaAdjustment = toolbarMinimizationSafeAreaAdjustment,
                    toolbarMinimizationRestoration = toolbarMinimizationRestoration,
                    toolbarMinimizationBars = toolbarMinimizationBars,
                    content = { root() },
                )
            } else {
                val backTitle = androidx.compose.ui.res.stringResource(R.string.blazeui_back)
                BlazeNavigationStack(
                    toolbar = { backButton(backTitle) { path.removeLast() } },
                    titleDisplayMode = destinationTitleMode(
                        rootItem.titleDisplayMode ?: BlazeNavigationBarTitleDisplayMode.Automatic,
                        item.titleDisplayMode ?: BlazeNavigationBarTitleDisplayMode.Automatic),
                    windowInsets = windowInsets,
                    containerBackground = containerBackground,
                    searchToolbarBehavior = searchToolbarBehavior,
                    titleAlignment = titleAlignment,
                    toolbarMinimizationBehavior = toolbarMinimizationBehavior,
                    toolbarMinimizationSafeAreaAdjustment = toolbarMinimizationSafeAreaAdjustment,
                    toolbarMinimizationRestoration = toolbarMinimizationRestoration,
                    toolbarMinimizationBars = toolbarMinimizationBars,
                    content = { navigationDestination(route) },
                )
            }
        } }
    }

    val view = LocalView.current
    val cornerOverride = LocalDisplayCornerRadius.current
    fun readDisplayCardCornersDp(): Pair<Float, Float> {
        val insets = view.rootWindowInsets
        val topPx = if (insets != null) maxOf(
            insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f,
            insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius?.toFloat() ?: 0f,
        ) else 0f
        val bottomPx = if (insets != null) maxOf(
            insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius?.toFloat() ?: 0f,
            insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius?.toFloat() ?: 0f,
        ) else 0f
        return NavigationTransition.resolveCardCornersDp(cornerOverride, topPx / density, bottomPx / density)
    }
    var displayCorners by remember(cornerOverride, density) { mutableStateOf(readDisplayCardCornersDp()) }
    val (cardTopCorner, cardBottomCorner) = if (cornerOverride != null) {
        NavigationTransition.resolveCardCornersDp(cornerOverride, 0f, 0f)
    } else displayCorners
    val cardCorner = maxOf(cardTopCorner, cardBottomCorner)
    val hasCardCorners = cardTopCorner > 0f || cardBottomCorner > 0f
    val zoomClipPath = remember { Path() }
    val zoomShadowPaint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
    val pages = rememberGlassBackdrop()
    val inSheet = LocalGlassSheetViewport.current != null
    if (inSheet) pages.layer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Auto
    val host = LocalGlassBackdrop.current
    stackCoords?.takeIf { !inSheet && host != null }?.let { stack ->
        DisposableEffect(host, stack) {
            host!!.bufferedStacks += stack
            onDispose { host.bufferedStacks -= stack }
        }
    }
    val usePagesBackdrop by remember { derivedStateOf {
        val fromSpec = barFrom?.let { bars[it] }
        val toSpec = bars[barTo]
        val activePageBackdropReady = (toSpec ?: fromSpec)?.backdrop?.let {
            it.coordinates?.isAttached == true && it.size != androidx.compose.ui.unit.IntSize.Zero } == true
        showLowerNow.value || (fromSpec != null && toSpec != null) || !activePageBackdropReady
    } }

    fun zoomCardFrame(s: Float): Pair<Rect, Float> {
        val w = widthPx.toFloat().coerceAtLeast(1f)
        val h = heightPx.toFloat().coerceAtLeast(1f)
        val fallbackSide = GlassTransitionSpecs.FALLBACK_SOURCE_WIDTH_DP * density
        val fallback = Rect((w - fallbackSide) / 2f, (h - fallbackSide) / 2f, (w + fallbackSide) / 2f, (h + fallbackSide) / 2f)
        val src = zoomSource?.boundsIn(stackCoords) ?: zoomSourceRect ?: fallback
        val t = s.coerceIn(0f, 1f)
        val cw = (w + (src.width - w) * t).coerceAtLeast(1f)
        val ch = (h + (src.height - h) * t).coerceAtLeast(1f)
        val cx = w / 2f + (src.center.x - w / 2f) * t + zoomDragX.value * (1f - t)
        val cy = h / 2f + (src.center.y - h / 2f) * t + zoomDragY.value * (1f - t)
        val srcCorner = (zoomSource?.cornerRadiusDp ?: GlassListMetrics.CORNER) * density
        val dstCorner = if (showLower) cardCorner * density else 0f
        val rPx = (dstCorner + (srcCorner - dstCorner) * t).coerceIn(0f, minOf(cw, ch) / 2f)
        return Rect(cx - cw / 2f, cy - ch / 2f, cx + cw / 2f, cy + ch / 2f) to rPx
    }

    val insetTracker = if (windowInsets === AutomaticNavigationTopInsets && !isCompactHeight()) {
        val system = BlazeNavigationStackDefaults.windowInsets
        Modifier.trackConsumedNavigationInsets(consumedInsets, system, consumedInsets.remainingTopPx(system))
    } else Modifier
    Box(Modifier.fillSheetViewport().then(modifier).then(insetTracker).fillMaxSize()
        .onGloballyPositioned {
            stackCoords = it
            if (cornerOverride == null) {
                val latest = readDisplayCardCornersDp()
                if (latest != displayCorners) displayCorners = latest
            }
        }
        .onSizeChanged { widthPx = it.width; heightPx = it.height }) {
      Box(Modifier.fillMaxSize().then(if (usePagesBackdrop) Modifier.glassBackdropSource(pages) else Modifier)) {
        if (showLower) {
            (containerBackground ?: { BlazeNavigationStackDefaults.ContainerBackground() })()
        }
        for (depth in (if (showLower) upperDepth - 1 else upperDepth)..upperDepth) key("page-$depth") {
            val outer: Modifier
            val mid: Modifier
            val clip: Modifier
            if (depth < upperDepth) {
                val lowerOuter = if (activeZoom != null) {
                    Modifier.fillMaxSize().graphicsLayer {
                        val s = if (pendingPush) 1f else slide.value
                        val open = (1f - s).coerceIn(0f, 1f)
                        val minS = GlassTransitionSpecs.recededBackgroundScale(size.width / density)
                        val sc = 1f - (1f - minS) * open
                        scaleX = sc; scaleY = sc
                    }
                } else {
                    Modifier.fillMaxSize().graphicsLayer {
                        val s = if (pendingPush) 1f else slide.value
                        translationX = -NavigationTransition.PARALLAX * size.width * (1f - s)
                    }.drawBehind { drawCardShadow() }
                }
                val lowerClip = if (activeZoom == null && hasCardCorners) {
                    Modifier.fillMaxSize().clipContinuousCard(cardTopCorner, cardBottomCorner)
                } else Modifier.fillMaxSize()
                outer = lowerOuter
                mid = Modifier.fillMaxSize()
                clip = lowerClip
            } else {
                fun finishZoomDrag(pop: Boolean) {
                    if (pop) switchBar(upperDepth - 1)
                    scope.launch {
                        if (pop) {
                            launch { zoomDragX.animateTo(0f, GlassTransitionSpecs.zoomOutInteractivePositionSpring) }
                            launch { zoomDragY.animateTo(0f, GlassTransitionSpecs.zoomOutInteractivePositionSpring) }
                            slide.animateTo(1f, GlassTransitionSpecs.zoomOutInteractiveSpring)
                            popEndsGesture = true
                            path.removeLast()
                        } else {
                            launch { zoomDragX.animateTo(0f, GlassTransitionSpecs.zoomCancelSpring) }
                            launch { zoomDragY.animateTo(0f, GlassTransitionSpecs.zoomCancelSpring) }
                            slide.animateTo(0f, GlassTransitionSpecs.zoomCancelSpring)
                        }
                    }
                }
                val isLeaving by rememberUpdatedState(leaving != null)
                val zoomNestedScroll = remember(upperDepth, activeZoom, density) {
                    object : NestedScrollConnection {
                        var active = false
                        var rawY = 0f
                        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                            if (isLeaving || upperDepth <= 0 || source != NestedScrollSource.UserInput) return Offset.Zero
                            if (!active) {
                                val atTop = bars[upperDepth]?.atTop != false
                                if (!atTop || available.y <= 0f) return Offset.Zero
                                active = true; rawY = 0f
                            }
                            rawY = (rawY + available.y).coerceAtLeast(0f)
                            val h = heightPx.toFloat().coerceAtLeast(1f)
                            val p = (rawY / (h * 0.72f)).coerceIn(0f, 0.42f)
                            val dampY = IosScrollBounce.rubberBand((rawY / h).toDouble(), 0.55).toFloat() * h
                            scope.launch { slide.animateTo(p, GlassTransitionSpecs.zoomTrackingSpring) }
                            scope.launch { zoomDragY.animateTo(dampY, GlassTransitionSpecs.zoomTrackingSpring) }
                            return Offset(0f, available.y)
                        }
                        override suspend fun onPreFling(available: Velocity): Velocity {
                            if (!active) return Velocity.Zero
                            active = false
                            val h = heightPx.toFloat().coerceAtLeast(1f)
                            val p = (rawY / (h * 0.72f)).coerceIn(0f, 0.42f)
                            val vyDp = available.y / density
                            rawY = 0f
                            finishZoomDrag(p > 0.16f || vyDp > 500f)
                            return available
                        }
                    }
                }
                val outerMod = if (activeZoom != null) {
                    Modifier.fillMaxSize()
                        .nestedScroll(zoomNestedScroll)
                        .then(if (leaving == null && upperDepth > 0) Modifier.pointerInput(upperDepth, activeZoom) {
                            zoomSwipeBack(
                                widthPx = { widthPx.toFloat() },
                                heightPx = { heightPx.toFloat() },
                                onDrag = { p, dx, dy ->
                                    scope.launch { slide.animateTo(p, GlassTransitionSpecs.zoomTrackingSpring) }
                                    scope.launch { zoomDragX.animateTo(dx, GlassTransitionSpecs.zoomTrackingSpring) }
                                    scope.launch { zoomDragY.animateTo(dy, GlassTransitionSpecs.zoomTrackingSpring) }
                                },
                                onEnd = ::finishZoomDrag,
                                density = density,
                            )
                        } else Modifier)
                        .then(if (showLower) Modifier.drawBehind {
                            val s = if (pendingPush) 1f else slide.value
                            val (rect, rPx) = zoomCardFrame(s)
                            val t = s.coerceIn(0f, 1f)
                            val shadowFade = (kotlin.math.sin(t * Math.PI.toFloat()) * 1.4f).coerceIn(0f, 1f)
                            if (shadowFade > 0.01f) {
                                drawZoomCardShadow(zoomShadowPaint, rect, rPx, shadowFade, density)
                            }
                        }.drawWithContent {
                            val s = if (pendingPush) 1f else slide.value
                            val (rect, rPx) = zoomCardFrame(s)
                            zoomClipPath.rewind()
                            zoomClipPath.addRoundRect(RoundRect(rect, CornerRadius(rPx)))
                            clipPath(zoomClipPath) { this@drawWithContent.drawContent() }
                        } else Modifier)
                } else {
                    Modifier.fillMaxSize()
                        .then(if (leaving == null && upperDepth > 0) Modifier.pointerInput(upperDepth) {
                            contentSwipeBack(
                                widthPx = { widthPx.toFloat() },
                                systemEdgePx = { gestureEdgePx - (stackCoords?.takeIf { it.isAttached }?.positionInWindow()?.x ?: 0f) },
                                onDrag = { p ->
                                    dragging = true
                                    scope.launch { slide.animateTo(p, NavigationTransition.trackingSpring) }
                                },
                                onEnd = { pop, velocity -> finishSwipe(upperDepth, pop, velocity) },
                                onCancel = { dragging = false },
                                widthDp = { widthPx / density },
                            )
                        } else Modifier)
                }
                val midMod = if (activeZoom != null) {
                    Modifier.fillMaxSize().graphicsLayer {
                        if (showLower) {
                            val s = if (pendingPush) 1f else slide.value
                            val (rect, _) = zoomCardFrame(s)
                            val w = size.width.coerceAtLeast(1f)
                            val sc = (rect.width / w).coerceIn(0.45f, 1.05f)
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            scaleX = sc; scaleY = sc
                            translationX = rect.center.x - w / 2f
                            translationY = rect.top
                            val t = s.coerceIn(0f, 1f)
                            alpha = ((1f - t) / 0.55f).coerceIn(0f, 1f)
                        } else {
                            scaleX = 1f; scaleY = 1f; translationX = 0f; translationY = 0f; alpha = 1f
                        }
                    }
                } else {
                    Modifier.fillMaxSize().graphicsLayer {
                        val s = if (pendingPush) 1f else slide.value
                        translationX = s * size.width
                    }.then(if (showLower) Modifier.drawBehind { drawCardShadow() } else Modifier)
                }
                val clipMod = if (activeZoom == null && showLower && hasCardCorners) {
                    Modifier.fillMaxSize().clipContinuousCard(cardTopCorner, cardBottomCorner)
                } else Modifier.fillMaxSize()
                outer = outerMod
                mid = midMod
                clip = clipMod
            }
            Box(outer) {
                Box(mid) {
                    Box(clip) {
                        Page(depth, if (depth < upperDepth) now.getOrNull(depth - 1) else upperRoute)
                    }
                }
                if (depth < upperDepth && activeZoom != null) {
                    Box(Modifier.fillMaxSize().graphicsLayer {
                        val s = if (pendingPush) 1f else slide.value
                        alpha = (1f - s).coerceIn(0f, 1f)
                    }.background(Color.Black.copy(alpha = GlassTransitionSpecs.ZOOM_DIMMING_OPACITY)))
                }
            }
            if (depth < upperDepth && activeZoom == null) {
                Box(Modifier.fillMaxSize().graphicsLayer {
                    val s = if (pendingPush) 1f else slide.value
                    alpha = (1f - s).coerceIn(0f, 1f)
                }.background(Color.Black.copy(alpha = NavigationTransition.DIMMING)))
            }
        }
      }
        HostedNavigationBars(bars, { barFrom }, { barTo }, barClock, if (usePagesBackdrop) pages else null, stackCoords)
    }
}

private const val RESTING_BAR_WARM_UP_S = 0.05f

@Composable
private fun HostedNavigationBars(bars: Map<Int, HostedNavigationBarSpec>, barFrom: () -> Int?, barTo: () -> Int,
    barClock: Animatable<Float, *>, pages: GlassBackdrop?, stack: LayoutCoordinates?) {
    val fromSpec = barFrom()?.let { bars[it] }
    val toSpec = bars[barTo()]
    val active = toSpec ?: fromSpec ?: return
    val barBackdrop = pages ?: active.backdrop
    val morphing = fromSpec != null && toSpec != null
    val warmsUp by remember(barClock) { derivedStateOf {
        barClock.value >= GlassTransitionSpecs.TOOLBAR_SETTLE_S - RESTING_BAR_WARM_UP_S
    } }
    val bottom = LocalBottomBarRecording.current
    val host = LocalGlassBackdrop.current
    val clearance = LocalTabBarBottomClearance.current
    val barModifier = if (bottom != null && host != null && bottom.recordingHost === host &&
        pages == null && !morphing && active.visible && stack != null && stack.size == host.size &&
        LocalGlassSheetViewport.current == null) {
        DisposableEffect(host, bottom) {
            bottom.coordinates = host.coordinates
            bottom.size = host.size
            host.bottomBars.add(bottom)
            onDispose { host.bottomBars.remove(bottom) }
        }
        Modifier.drawWithContent {
            val root = host.coordinates
            if (!bottom.recording || root == null || !root.isAttached || !stack.isAttached ||
                stack.size != root.size || stack.positionInWindow() != root.positionInWindow() ||
                (active.topDp + BLAZE_NAVIGATION_BAR_HEIGHT + clearance).dp.toPx() >= size.height) drawContent()
        }
    } else Modifier
    Box(barModifier.fillMaxSize().drawWithContent { if (!morphing || warmsUp) drawContent() }
        .graphicsLayer { alpha = if (morphing) 0f else 1f }) {
        GlassNavigationBarImpl(
            title = active.title,
            modifier = Modifier.offset(y = active.topDp.dp),
            leadingGroups = active.leadingGroups,
            principal = active.principal,
            trailing = active.trailing,
            visible = active.visible,
            titleAlpha = active.titleAlpha,
            subtitleAlpha = active.subtitleAlpha,
            backdrop = barBackdrop,
            dark = active.dark,
            accent = active.accent,
            subtitle = active.subtitle,
            titleAlignment = active.titleAlignment,
            overflowMenu = active.overflowMenu,
            minimizationProgress = active.minimizationProgress,
            titleMenu = active.titleMenu,
        )
    }
    if (morphing) MorphingGlassNavigationBar(fromSpec, toSpec, barClock.value, barBackdrop)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawZoomCardShadow(
    paint: android.graphics.Paint,
    rect: Rect,
    radiusPx: Float,
    fade: Float,
    density: Float,
) {
    val shadowAlpha = (GlassTransitionSpecs.ZOOM_SHADOW_OPACITY * fade).coerceIn(0f, 1f)
    paint.color = android.graphics.Color.TRANSPARENT
    paint.setShadowLayer(
        GlassTransitionSpecs.ZOOM_SHADOW_RADIUS_DP * density,
        0f,
        GlassTransitionSpecs.ZOOM_SHADOW_Y_OFFSET_DP * density,
        Color.Black.copy(alpha = shadowAlpha).toArgb(),
    )
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.drawRoundRect(rect.left, rect.top, rect.right, rect.bottom, radiusPx, radiusPx, paint)
    }
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.zoomSwipeBack(
    widthPx: () -> Float,
    heightPx: () -> Float,
    onDrag: (progress: Float, dragX: Float, dragY: Float) -> Unit,
    onEnd: (pop: Boolean) -> Unit,
    density: Float,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val slop = viewConfiguration.touchSlop
    var started = false
    val tracker = VelocityTracker()
    var progress = 0f
    tracker.addPosition(down.uptimeMillis, down.position)
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id } ?: break
        val dx = change.position.x - down.position.x
        val dy = change.position.y - down.position.y
        if (!started) {
            if (!change.pressed || change.isConsumed) return@awaitEachGesture
            if (dy < -slop && abs(dy) > abs(dx)) return@awaitEachGesture
            if (dx < -slop && abs(dx) > abs(dy)) return@awaitEachGesture
            if (dx > slop || dy > slop) started = true else continue
        }
        if (!change.pressed) break
        change.consume()
        tracker.addPosition(change.uptimeMillis, change.position)
        val h = heightPx().coerceAtLeast(1f)
        val w = widthPx().coerceAtLeast(1f)
        val dist = hypot(dx.coerceAtLeast(0f), dy.coerceAtLeast(0f))
        progress = (dist / (h * 0.72f)).coerceIn(0f, 0.42f)
        val dampX = IosScrollBounce.rubberBand((dx / w).toDouble(), 0.45).toFloat() * w
        val dampY = IosScrollBounce.rubberBand((dy / h).toDouble(), 0.55).toFloat() * h
        onDrag(progress, dampX, dampY)
    }
    if (!started) return@awaitEachGesture
    val vel = tracker.calculateVelocity()
    val vxDp = vel.x / density
    val vyDp = vel.y / density
    val pop = progress > 0.16f || vyDp > 500f || vxDp > 500f
    onEnd(pop)
}

private fun Modifier.clipContinuousCard(topCornerDp: Float, bottomCornerDp: Float): Modifier =
    drawWithCache {
        val cutouts = continuousCornerCutouts(size, topCornerDp * density, bottomCornerDp * density)
        onDrawWithContent {
            withTransform({
                clipRect(0f, 0f, size.width, size.height)
                for (corner in cutouts) clipPath(corner, ClipOp.Difference)
            }) { this@onDrawWithContent.drawContent() }
        }
    }

internal fun continuousCornerCutouts(size: Size, topR: Float, bottomR: Float): List<Path> {
    val cx = size.width / 2f; val cy = size.height / 2f
    fun cutout(r: Float, right: Float, down: Float): Path {
        val curve = continuousCorner(size, r, topR, bottomR)
        fun x(v: Double) = cx + right * v.toFloat()
        fun y(v: Double) = cy + down * v.toFloat()
        val outX = cx + right * (cx + 1f); val outY = cy + down * (cy + 1f)
        return Path().apply {
            moveTo(outX, y(curve.first().second))
            for ((px, py) in curve) lineTo(x(px), y(py))
            lineTo(x(curve.last().first), outY)
            lineTo(outX, outY)
            close()
        }
    }
    return buildList {
        if (topR > 0f) { add(cutout(topR, -1f, -1f)); add(cutout(topR, 1f, -1f)) }
        if (bottomR > 0f) { add(cutout(bottomR, -1f, 1f)); add(cutout(bottomR, 1f, 1f)) }
    }
}

private val CARD_SHADOW_LEFT_STOPS = Array(9) { i ->
    val d = 3f * (8 - i) / 8f
    i / 8f to Color.Black.copy(alpha = NavigationTransition.CARD_SHADOW_OPACITY * 0.5f * erfc(d / 1.4142135f))
}
private val CARD_SHADOW_RIGHT_STOPS = Array(9) { i ->
    val d = 3f * i / 8f
    i / 8f to Color.Black.copy(alpha = NavigationTransition.CARD_SHADOW_OPACITY * 0.5f * erfc(d / 1.4142135f))
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCardShadow() {
    val sigma = NavigationTransition.CARD_SHADOW_RADIUS / 2f * density
    val reach = 3f * sigma
    drawRect(
        Brush.horizontalGradient(*CARD_SHADOW_LEFT_STOPS, startX = -reach, endX = 0f),
        topLeft = Offset(-reach, 0f),
        size = Size(reach, size.height),
    )
    drawRect(
        Brush.horizontalGradient(*CARD_SHADOW_RIGHT_STOPS, startX = size.width, endX = size.width + reach),
        topLeft = Offset(size.width, 0f),
        size = Size(reach, size.height),
    )
}

private fun erfc(x: Float): Float {
    val t = 1f / (1f + 0.3275911f * abs(x))
    val y = t * (0.254829592f + t * (-0.284496736f + t * (1.421413741f + t * (-1.453152027f + t * 1.061405429f))))
    val e = y * kotlin.math.exp(-x * x)
    return if (x >= 0f) e else 2f - e
}

internal class NavigationBarSlot(
    private val depth: Int,
    private val bars: MutableMap<Int, HostedNavigationBarSpec>,
    val pagesMoving: State<Boolean>,
    val isTopPage: State<Boolean>,
) {
    fun set(spec: HostedNavigationBarSpec) { bars[depth] = spec }
    fun clear() { bars.remove(depth) }
}

internal val LocalTopSearchProgress = compositionLocalOf { 0f }

internal fun usesStackedTopSearch(
    hasSearchable: Boolean,
    inTabView: Boolean,
    searchActivation: BlazeTabSearchActivation,
    hasToolbarSearchPlacement: Boolean,
): Boolean = hasSearchable && inTabView && searchActivation != BlazeTabSearchActivation.SearchTabSelection && !hasToolbarSearchPlacement

internal val LocalNavigationBarSlot = compositionLocalOf<NavigationBarSlot?> { null }

internal val LocalHostedBarBackdrop = compositionLocalOf<GlassBackdrop?> { null }

internal object NavigationTransition {
    const val PARALLAX = 0.3f
    const val DIMMING = 0.1f
    const val DURATION = 0.35f
    const val POP_DISTANCE = 187.5f
    private fun response(dampingRatio: Float, response: Float) =
        spring<Float>(dampingRatio = dampingRatio, stiffness = (2f * Math.PI.toFloat() / response).let { it * it })
    val slideSpring = response(1f, 0.3f)
    val trackingSpring = response(0.85f, 0.08f)
    val releaseSpring = response(0.85f, 0.3f)
    const val RUBBER_BAND_EXTENT = 0.5
    const val CARD_SHADOW_OPACITY = 0.04f
    const val CARD_SHADOW_RADIUS = 12f

    const val BAR_SWITCH = 0.2f
    private const val BAR_OUT_END = 0.1f / BAR_SWITCH
    private const val BAR_IN_START = 0.12f / BAR_SWITCH
    fun barOut(fraction: Float) = (1f - fraction / BAR_OUT_END).coerceIn(0f, 1f)
    fun barIn(fraction: Float) = ((fraction - BAR_IN_START) / (1f - BAR_IN_START)).coerceIn(0f, 1f)

    fun resolveCardCornersDp(overrideDp: Float?, topReportedDp: Float, bottomReportedDp: Float): Pair<Float, Float> {
        if (overrideDp != null) {
            val r = overrideDp.coerceAtLeast(0f)
            return r to r
        }
        if (topReportedDp > 0f || bottomReportedDp > 0f) {
            return topReportedDp.coerceAtLeast(0f) to bottomReportedDp.coerceAtLeast(0f)
        }
        return DISPLAY_CORNER_RADIUS to DISPLAY_CORNER_RADIUS
    }

    fun isMoving(dragging: Boolean, slide: Float, zoomDragX: Float, zoomDragY: Float): Boolean =
        dragging || abs(slide) > 0.0005f || abs(zoomDragX) > 0.5f || abs(zoomDragY) > 0.5f

    fun rubberBanded(raw: Float): Float = popRubberBand(raw)
}

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.contentSwipeBack(
    widthPx: () -> Float,
    systemEdgePx: () -> Float,
    onDrag: (Float) -> Unit,
    onEnd: (pop: Boolean, velocity: Float) -> Unit,
    onCancel: () -> Unit,
    widthDp: () -> Float,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    if (down.position.x < systemEdgePx()) return@awaitEachGesture
    val slop = viewConfiguration.touchSlop
    var started = false
    val tracker = VelocityTracker()
    val stats = NavigationPopStatistics()
    var moved = false
    var percent = 0f
    var liftVelocity = 0f
    tracker.addPosition(down.uptimeMillis, down.position)
    try {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            val dx = change.position.x - down.position.x
            val dy = change.position.y - down.position.y
            if (!started) {
                if (!change.pressed || change.isConsumed) return@awaitEachGesture
                if (abs(dy) > slop && abs(dy) > abs(dx)) return@awaitEachGesture
                if (dx < -slop) return@awaitEachGesture
                if (dx > slop && dx > abs(dy)) started = true else continue
            }
            change.consume()
            tracker.addPosition(change.uptimeMillis, change.position)
            val w = widthPx().coerceAtLeast(1f)
            liftVelocity = tracker.calculateVelocity().x / w
            val t = change.uptimeMillis / 1000.0
            if (stats.samples == 0) stats.first(t, (dx / w).toDouble(), liftVelocity.toDouble())
            else { stats.update(t, (dx / w).toDouble(), liftVelocity.toDouble()); moved = true }
            if (!change.pressed) break
            percent = NavigationTransition.rubberBanded(dx / w)
            onDrag(percent)
        }
    } finally {
        if (started) onCancel()
    }
    if (!started) return@awaitEachGesture
    val (pop, velocity) = stats.decide(percent.toDouble(), widthDp().toDouble(), liftVelocity.toDouble(), moved)
    onEnd(pop, velocity.toFloat())
}

internal class SystemBackSwipe {
    var interactive = false
        private set
    private var startX = 0f
    private var lastX = Float.NaN
    private var lastY = Float.NaN
    private var lifted = false
    private var moved = false
    private var percent = 0f
    private var liftVelocity = 0f
    private val tracker = VelocityTracker()
    private val stats = NavigationPopStatistics()

    fun start(event: BackEventCompat, interactive: Boolean, timeMillis: Long = SystemClock.uptimeMillis()) {
        this.interactive = interactive
        startX = event.touchX; lastX = event.touchX; lastY = event.touchY
        lifted = false; moved = false; percent = 0f; liftVelocity = 0f
        tracker.resetTracking(); stats.reset()
        tracker.addPosition(timeMillis, Offset(event.touchX, event.touchY))
    }

    fun progress(event: BackEventCompat, widthPx: Float, timeMillis: Long = SystemClock.uptimeMillis()): Float? {
        if (!interactive || lifted || widthPx <= 0f) return null
        if (event.touchX == lastX && event.touchY == lastY) { lifted = true; return null }
        lastX = event.touchX; lastY = event.touchY
        tracker.addPosition(timeMillis, Offset(event.touchX, event.touchY))
        val raw = (event.touchX - startX) / widthPx
        liftVelocity = tracker.calculateVelocity().x / widthPx
        if (stats.samples == 0) stats.first(timeMillis / 1000.0, raw.toDouble(), liftVelocity.toDouble())
        else { stats.update(timeMillis / 1000.0, raw.toDouble(), liftVelocity.toDouble()); moved = true }
        percent = NavigationTransition.rubberBanded(raw)
        return percent
    }

    fun finish(widthDp: Float): Pair<Boolean, Float> {
        val (pop, v) = stats.decide(percent.toDouble(), widthDp.toDouble(), liftVelocity.toDouble(), moved)
        interactive = false
        return pop to v.toFloat()
    }
}

/**
 * A page with a navigation bar, like SwiftUI's `NavigationStack { content }`: title and glass buttons in a bar under the
 * status bar, the scroll edge effect under the bar while the content is scrolled, optional bottom glass toolbar
 * ([BlazeToolbarItemPlacement.BottomBar]), and with a search the glass search field at the bottom, which hides the bar while
 * it is focused (Android's back gesture closes it, as the close button does).
 *
 * As in SwiftUI, title, toolbar and search sit on the content: [Modifier.navigationTitle], [Modifier.navigationSubtitle],
 * [Modifier.toolbar], [Modifier.searchable], [Modifier.navigationBarTitleDisplayMode]. The parameters of the same name
 * do the same from outside and win over the content's.
 *
 * ```
 * BlazeNavigationStack {
 *     BlazeForm(Modifier.navigationTitle("Appearance")) { … }
 * }
 * ```
 *
 * [BlazeList], [BlazeForm] and [blazeVerticalScroll] keep clear of the bars by themselves, as SwiftUI's `List` and
 * `ScrollView` do. Other content gets that room as the [PaddingValues] of [content]; read it while laying out (e.g.
 * `Modifier.padding(it)`), not while composing: it changes every frame of that animation.
 */
@Composable
fun BlazeNavigationStack(
    navigationTitle: String? = null,
    modifier: Modifier = Modifier,
    toolbar: (BlazeToolbarScope.() -> Unit)? = null,
    searchable: BlazeSearchState? = null,
    searchPrompt: String = "Search",
    scrollState: ScrollState? = null,
    windowInsets: WindowInsets = AutomaticNavigationTopInsets,
    containerBackground: (@Composable () -> Unit)? = null,
    titleDisplayMode: BlazeNavigationBarTitleDisplayMode = BlazeNavigationBarTitleDisplayMode.Automatic,
    navigationSubtitle: String? = null,
    searchToolbarBehavior: BlazeSearchToolbarBehavior = BlazeSearchToolbarBehavior.Automatic,
    titleAlignment: BlazeToolbarTitleAlignment = BlazeToolbarTitleAlignment.Automatic,
    toolbarOverflowMenu: (BlazeActionsScope.() -> Unit)? = null,
    toolbarMinimizationBehavior: BlazeToolbarMinimizationBehavior = BlazeToolbarMinimizationBehavior.Automatic,
    toolbarMinimizationSafeAreaAdjustment: BlazeToolbarMinimizationSafeAreaAdjustment = BlazeToolbarMinimizationSafeAreaAdjustment.Automatic,
    toolbarMinimizationRestoration: BlazeToolbarMinimizationRestoration = BlazeToolbarMinimizationRestoration.Automatic,
    toolbarMinimizationBars: Set<BlazeToolbarPlacement> = setOf(BlazeToolbarPlacement.Automatic),
    content: @Composable (PaddingValues) -> Unit,
) {
    val ownItem = remember { GlassNavigationItem() }
    val item = LocalStackPageItem.current ?: ownItem
    val pageToolbar = item.toolbar
    val mergedToolbar: (BlazeToolbarScope.() -> Unit)? = when {
        toolbar != null && pageToolbar != null -> { { toolbar(); pageToolbar() } }
        else -> toolbar ?: pageToolbar
    }
    val search = searchable ?: item.search
    NavigationPage(
        item = item,
        navigationTitle = navigationTitle ?: item.title.orEmpty(),
        modifier = modifier,
        toolbar = mergedToolbar,
        searchable = search,
        searchPrompt = if (searchable == null) item.searchPrompt ?: searchPrompt else searchPrompt,
        scrollState = scrollState,
        windowInsets = windowInsets,
        containerBackground = containerBackground,
        titleDisplayMode = if (titleDisplayMode != BlazeNavigationBarTitleDisplayMode.Automatic) titleDisplayMode
            else item.titleDisplayMode ?: BlazeNavigationBarTitleDisplayMode.Automatic,
        navigationSubtitle = navigationSubtitle ?: item.subtitle,
        searchToolbarBehavior = searchToolbarBehavior,
        titleAlignment = titleAlignment,
        toolbarOverflowMenu = toolbarOverflowMenu,
        toolbarMinimizationBehavior = toolbarMinimizationBehavior,
        toolbarMinimizationSafeAreaAdjustment = toolbarMinimizationSafeAreaAdjustment,
        toolbarMinimizationRestoration = toolbarMinimizationRestoration,
        toolbarMinimizationBars = toolbarMinimizationBars,
        content = content,
    )
}

internal fun pickerRowTapAllowed(closing: Boolean): Boolean = !closing

@Composable
internal fun PickerPageOverlay(request: PickerPageRequest?, onClose: () -> Unit) {
    if (request == null) return
    var closing by remember(request) { mutableStateOf(false) }
    val progress = remember(request) { Animatable(1f) }
    val slide = remember { spring<Float>(dampingRatio = 1f, stiffness = (2f * Math.PI.toFloat() / 0.4f).let { it * it }) }
    LaunchedEffect(request) { progress.animateTo(0f, slide) }
    LaunchedEffect(closing) {
        if (closing) {
            progress.animateTo(1f, slide)
            onClose()
        }
    }
    fun close() { closing = true }
    GlassBackHandler { close() }
    var widthPx by remember { mutableIntStateOf(0) }
    Box(
        Modifier.fillMaxSize()
            .onSizeChanged { widthPx = it.width }
            .graphicsLayer { translationX = progress.value * widthPx },
    ) {
        val backTitle = androidx.compose.ui.res.stringResource(R.string.blazeui_back)
        BlazeNavigationStack(
            toolbar = { backButton(backTitle) { close() } },
            titleDisplayMode = BlazeNavigationBarTitleDisplayMode.Inline,
        ) {
            Box(Modifier.fillMaxSize().padding(top = GlassListMetrics.COMPACT_TOP_MARGIN.dp)) {
                BlazeList(Modifier.navigationTitle(request.title)) {
                    val selectedIndex = request.selectedIndex
                    request.rows().forEachIndexed { index, row ->
                        item(key = row.key, onClick = {
                            if (pickerRowTapAllowed(closing) && request.choose(row)) close()
                        }) {
                            InlinePickerOptionRow(request.label(row.option), index == selectedIndex, request.accent)
                        }
                    }
                }
            }
        }
    }
}

private val LocalStackPageItem = compositionLocalOf<GlassNavigationItem?> { null }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NavigationPage(
    item: GlassNavigationItem,
    navigationTitle: String,
    modifier: Modifier = Modifier,
    toolbar: (BlazeToolbarScope.() -> Unit)? = null,
    searchable: BlazeSearchState? = null,
    searchPrompt: String = "Search",
    scrollState: ScrollState? = null,
    windowInsets: WindowInsets = BlazeNavigationStackDefaults.windowInsets,
    containerBackground: (@Composable () -> Unit)? = null,
    titleDisplayMode: BlazeNavigationBarTitleDisplayMode = BlazeNavigationBarTitleDisplayMode.Automatic,
    navigationSubtitle: String? = null,
    searchToolbarBehavior: BlazeSearchToolbarBehavior = BlazeSearchToolbarBehavior.Automatic,
    titleAlignment: BlazeToolbarTitleAlignment = BlazeToolbarTitleAlignment.Automatic,
    toolbarOverflowMenu: (BlazeActionsScope.() -> Unit)? = null,
    toolbarMinimizationBehavior: BlazeToolbarMinimizationBehavior = BlazeToolbarMinimizationBehavior.Automatic,
    toolbarMinimizationSafeAreaAdjustment: BlazeToolbarMinimizationSafeAreaAdjustment = BlazeToolbarMinimizationSafeAreaAdjustment.Automatic,
    toolbarMinimizationRestoration: BlazeToolbarMinimizationRestoration = BlazeToolbarMinimizationRestoration.Automatic,
    toolbarMinimizationBars: Set<BlazeToolbarPlacement> = setOf(BlazeToolbarPlacement.Automatic),
    content: @Composable (PaddingValues) -> Unit,
) {
    val background = rememberUnbufferedBackdrop()
    val page = rememberGlassBackdrop()
    var pickerPage by remember { mutableStateOf<PickerPageRequest?>(null) }
    val inSheet = LocalGlassSheetViewport.current != null
    if (inSheet) page.layer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Auto
    val dark = isBlazeDark()
    val density = LocalDensity.current
    val bold = blazeBoldText()
    val compact = isCompactHeight()
    val usesAutomaticTop = windowInsets === AutomaticNavigationTopInsets && !compact
    val stackInsets = LocalConsumedNavigationInsets.current
    val ownInsets = remember { ConsumedNavigationInsets() }
    val systemInsets = BlazeNavigationStackDefaults.windowInsets
    val automaticTopPx = (stackInsets ?: ownInsets).remainingTopPx(systemInsets)
    val top = when {
        compact -> COMPACT_NAVIGATION_BAR_TOP
        usesAutomaticTop -> automaticTopPx / density.density
        else -> windowInsets.getTop(density) / density.density
    }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val slot = LocalNavigationBarSlot.current
    val isTopPage = slot?.isTopPage?.value ?: true
    val rememberedSearchable = remember { RememberedSearchValue<BlazeSearchState?>(null) }
    val rememberedSearchPrompt = remember { RememberedSearchValue(searchPrompt) }
    val rememberedScopesBinding = remember { RememberedSearchValue<SearchScopesBinding?>(null) }
    SideEffect {
        rememberedSearchable.update(searchable)
        rememberedSearchPrompt.update(searchPrompt)
        rememberedScopesBinding.update(item.searchScopes)
    }
    val searchable = searchable ?: rememberedSearchable.value
    val searchPrompt = rememberedSearchPrompt.value
    val focused = searchable?.focused == true
    val tabSearchActivation = LocalBlazeTabSearchActivationRequest.current
    var handledSearchActivation by remember { mutableIntStateOf(0) }
    LaunchedEffect(tabSearchActivation, searchable) {
        if (tabSearchActivation > handledSearchActivation && searchable != null) {
            handledSearchActivation = tabSearchActivation
            searchable.focused = true
            searchable.editing = true
        }
    }
    val searchFocusBinding = item.searchFocus
    val searchFocusExternal = searchFocusBinding?.isExternallyFocused() ?: false
    val searchFocusSync = remember(searchable, searchFocusBinding) {
        if (searchable != null && searchFocusBinding != null) SearchFocusSync(searchable, searchFocusBinding) else null
    }
    LaunchedEffect(searchFocusSync, searchFocusExternal, searchable?.closeRequest) {
        if (searchFocusSync?.receive() == true) {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }
    LaunchedEffect(searchFocusSync, searchable?.editing) { searchFocusSync?.report() }
    val scopesBinding = item.searchScopes ?: rememberedScopesBinding.value
    var scopesTextBegun by remember(searchable) { mutableStateOf(false) }
    var dismissedCompletion by remember(searchable) { mutableStateOf<String?>(null) }
    var dismissedSuggestionCompletion by remember(searchable) { mutableStateOf<String?>(null) }
    val reofferRequest = searchable?.suggestionReofferRequest ?: 0
    var handledReoffer by remember(searchable) { mutableIntStateOf(reofferRequest) }
    LaunchedEffect(searchable, reofferRequest) {
        if (handledReoffer != reofferRequest) {
            handledReoffer = reofferRequest
            dismissedSuggestionCompletion = null
        }
    }
    LaunchedEffect(searchable) {
        val state = searchable
        if (state != null) {
            snapshotFlow { Triple(state.focused, state.editing, state.text) }.collect { (isFocused, _, text) ->
                scopesTextBegun = searchTextEntryBegun(scopesTextBegun, isFocused, text, dismissedCompletion)
            }
        }
    }
    val scopesVisible by remember(searchable, scopesBinding) {
        derivedStateOf {
            val binding = scopesBinding
            val state = searchable
            binding != null && state != null && searchScopesVisible(
                binding.entries.size, binding.activation, state.focused, state.editing, state.text, state.progress,
                textEntryBegun = scopesTextBegun, completion = dismissedCompletion,
            )
        }
    }
    val scopesProgress = remember { Animatable(0f) }
    val scopeBarShown by remember { derivedStateOf { scopesProgress.value > 0.001f } }
    LaunchedEffect(scopesVisible) {
        scopesProgress.animateTo(
            if (scopesVisible) 1f else 0f,
            spring(dampingRatio = 1f, stiffness = (2f * Math.PI.toFloat() / 0.20f).let { it * it }, visibilityThreshold = 0.001f),
        )
    }
    val suggestionsBinding = item.searchSuggestions
    val suggestionsVisibility = item.searchSuggestionsVisibility
    val suggestionsSnapshot = remember { RememberedSearchValue<List<SearchSuggestionEntry>>(emptyList()) }
    val suggestionsContentVisibility = remember { RememberedSearchValue(BlazeVisibility.Automatic) }
    val liveSuggestionEntries = suggestionsBinding?.entries ?: emptyList()
    val liveSuggestionVisibility = suggestionsVisibility?.content ?: BlazeVisibility.Automatic
    SideEffect {
        suggestionsSnapshot.update(liveSuggestionEntries)
        suggestionsContentVisibility.update(liveSuggestionVisibility)
    }
    val suggestionsVisible by remember(searchable) {
        derivedStateOf {
            val state = searchable
            state != null && searchSuggestionsContentVisible(
                suggestionsSnapshot.value.size, state.focused, state.progress, suggestionsContentVisibility.value,
                dismissedForText = dismissedSuggestionCompletion, text = state.text,
            )
        }
    }
    GlassBackHandler(focused && isTopPage) {
        searchable?.close()
    }
    val searchTrigger = searchable?.let { st ->
        BlazeBarItem(searchPrompt, BlazeSymbol.MagnifyingGlass) {
            st.focused = true
            st.editing = true
        }
    }
    val bar = buildGlassToolbar(searchTrigger, item.editMode, LocalContext.current, toolbar ?: {})
    val stackedSearch = usesStackedTopSearch(
        hasSearchable = searchable != null,
        inTabView = LocalInGlassTabView.current,
        searchActivation = LocalBlazeTabSearchActivation.current,
        hasToolbarSearchPlacement = bar.searchPlacement != null,
    )
    val initialSearchRevealed = stackedSearch && titleDisplayMode == BlazeNavigationBarTitleDisplayMode.Inline && !compact
    val detents = remember(item, initialSearchRevealed) {
        item.scrollDetents?.takeIf { item.scrollDetentsInitialOpen == initialSearchRevealed }
            ?: ScrollDetents(initialSearchRevealed).also {
                item.scrollDetents = it
                item.scrollDetentsInitialOpen = initialSearchRevealed
            }
    }
    val tracker = remember { ScrollEdgeTracker() }
    var gestureOffsetDp by remember { mutableFloatStateOf(0f) }
    val gestureTracker = remember(density.density) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                gestureOffsetDp = if (available.y > 0f) 0f else (gestureOffsetDp - consumed.y / density.density).coerceAtLeast(0f)
                return Offset.Zero
            }
        }
    }
    val scroll by rememberUpdatedState(scrollState)
    val attached = remember { AttachedScrollSources() }
    val parentObserver = LocalGlassScrollObserver.current
    val observer = remember(parentObserver) { reportingTo(attached, parentObserver) }
    val covering = remember { AttachedScrollSources() }
    val coverObserver = remember(parentObserver) { reportingTo(covering, parentObserver) }
    val ownSource by rememberUpdatedState(remember(scroll) { scroll?.let { ScrollStateSource(it) } })
    val pageScroll by remember { derivedStateOf { ownSource ?: attached.current } }
    val activeScroll by remember { derivedStateOf { covering.current ?: pageScroll } }
    val probe = rememberGlassScrollProbe()
    val scrollOffsetDp by remember { derivedStateOf {
        activeScroll?.let { it.offsetPx / density.density } ?: probe.offsetPx?.let { it / density.density }
            ?: if (tracker.atTop) 0f else maxOf(gestureOffsetDp, LARGE_TITLE_HEIGHT)
    } }
    val baseOverscroll = LocalOverscrollFactory.current
    val pullReporter = remember(baseOverscroll, density) { OverscrollPullReporter(baseOverscroll, density) }
    val overscrollDp by remember { derivedStateOf {
        activeScroll?.overscrollYPt ?: pullReporter.pullPt()
    } }
    val scrolled by remember { derivedStateOf { activeScroll?.let { it.offsetPx > 0f } ?: probe.offsetPx?.let { it > 0f } ?: !tracker.atTop } }
    val settled = remember { BooleanArray(1) }
    LaunchedEffect(Unit) { repeat(3) { withFrameNanos { } }; settled[0] = true }
    val search by rememberUpdatedState(searchable)
    val subtitleText = navigationSubtitle?.takeIf { it.isNotEmpty() }
    val isLarge = titleDisplayMode != BlazeNavigationBarTitleDisplayMode.Inline && !compact
    val largeHeaderHeight = LARGE_TITLE_HEIGHT + if (subtitleText != null) LARGE_SUBTITLE_HEIGHT else 0f
    detents.revealable = { if (stackedSearch) STACKED_SEARCH_CONTAINER_HEIGHT * (1f - (search?.progress ?: 0f)).coerceIn(0f, 1f) else 0f }
    detents.collapsible = { if (isLarge) largeHeaderHeight else 0f }
    LaunchedEffect(focused, stackedSearch) {
        if (focused && stackedSearch && (pageScroll?.offsetPx ?: probe.offsetPx ?: scrollOffsetDp) <= 0f) detents.open = true
    }
    val revealDp by remember { derivedStateOf { activeScroll?.revealedTopPt ?: 0f } }
    val isScrollingResults = activeScroll?.isScrollInProgress == true
    LaunchedEffect(isScrollingResults, stackedSearch) {
        if (stackedSearch && isScrollingResults && searchable?.editing == true) {
            searchable.editing = false
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }
    val largeCollapsed by remember(isLarge, largeHeaderHeight) {
        derivedStateOf { isLarge && scrollOffsetDp.coerceAtLeast(0f) >= largeHeaderHeight }
    }
    val edge = rememberBlazeScrollEdge(if (isLarge) largeCollapsed else scrolled) { settled[0] }
    val largeTitleAlpha = remember { Animatable(if (largeCollapsed) 0f else 1f) }
    LaunchedEffect(largeCollapsed) {
        if (!settled[0]) { largeTitleAlpha.snapTo(if (largeCollapsed) 0f else 1f); return@LaunchedEffect }
        largeTitleAlpha.animateTo(if (largeCollapsed) 0f else 1f,
            tween(LARGE_TITLE_FADE_MS, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)))
    }
    val scrollVelocity = remember { InlineTitleVelocity() }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { t -> scrollVelocity.sample(scrollOffsetDp - overscrollDp - revealDp, t) }
    }
    val inlineTitleReveal = remember { Animatable(if (largeCollapsed || !isLarge) 1f else 0f) }
    val inlineSubtitleReveal = remember { Animatable(if (largeCollapsed || !isLarge) 1f else 0f) }
    LaunchedEffect(largeCollapsed, isLarge) {
        if (!isLarge) { inlineTitleReveal.snapTo(1f); inlineSubtitleReveal.snapTo(1f); return@LaunchedEffect }
        val show = largeCollapsed
        val target = if (show) 1f else 0f
        if (!settled[0]) { inlineTitleReveal.snapTo(target); inlineSubtitleReveal.snapTo(target); return@LaunchedEffect }
        if (inlineTitleReveal.targetValue == target && inlineSubtitleReveal.targetValue == target) return@LaunchedEffect
        val speed = if (show) scrollVelocity.lastHidePtPerSecond else scrollVelocity.ptPerSecond
        if (!show) scrollVelocity.lastHidePtPerSecond = speed
        val (titleSpring, subtitleSpring) = inlineTitleSprings(show, speed)
        launch { inlineSubtitleReveal.animateTo(target, subtitleSpring) }
        inlineTitleReveal.animateTo(target, titleSpring)
    }
    val effectiveOverflowMenu: (BlazeActionsScope.() -> Unit)? = when {
        bar.overflowMenu != null && toolbarOverflowMenu != null -> {
            val a = bar.overflowMenu; val b = toolbarOverflowMenu
            { a(); b() }
        }
        else -> bar.overflowMenu ?: toolbarOverflowMenu
    }
    val hasBottomBar = bar.bottomBar.hasBottomToolbarContent()
    val minController = remember { ToolbarMinimizationController() }
    var isBarMinimized by remember { mutableStateOf(false) }
    LaunchedEffect(toolbarMinimizationBehavior, toolbarMinimizationRestoration) {
        snapshotFlow { scrollOffsetDp }.collect {
            isBarMinimized = minController.update(it, toolbarMinimizationBehavior, toolbarMinimizationRestoration)
        }
    }
    val minProgress = remember { Animatable(0f) }
    LaunchedEffect(isBarMinimized) {
        minProgress.animateTo(
            if (isBarMinimized) 1f else 0f,
            spring(dampingRatio = 1f, stiffness = (2f * Math.PI.toFloat() / 0.3f).let { it * it }),
        )
    }
    val topMinProgress = if (minimizationTargetsNavigationBar(toolbarMinimizationBars, hasBottomBar)) minProgress.value else 0f
    val bottomMinProgress = if (minimizationTargetsBottomBar(toolbarMinimizationBars, hasBottomBar)) minProgress.value else 0f
    val adjustSafeArea = toolbarMinimizationSafeAreaAdjustment == BlazeToolbarMinimizationSafeAreaAdjustment.Enabled
    val bottomInset = WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding().value
    val keyboard = if (LocalGlassSheetViewport.current != null) 0f else WindowInsets.ime.getBottom(density) / density.density
    val imeShown = WindowInsets.ime.getBottom(density) > 0 || WindowInsets.imeAnimationTarget.getBottom(density) > 0
    val keyboardBarShown = bar.keyboardBar.isNotEmpty() && imeShown
    val baseBottomClearance = ((if (hasBottomBar) BLAZE_TAB_BAR_BOTTOM_GAP + BAR_PLATTER_HEIGHT + bottomInset else 0f) - keyboard)
        .coerceAtLeast(0f)
    val floatingSearchTabClearance = LocalTabBarBottomClearance.current
    val tabClearance = (floatingSearchTabClearance - keyboard).coerceAtLeast(0f)
    val contentTop by rememberUpdatedState({
        val searchP = search?.progress ?: 0f
        val minShrink = if (adjustSafeArea) BLAZE_NAVIGATION_BAR_HEIGHT * topMinProgress else 0f
        val scopeBand = if (scopesBinding != null) SCOPE_TRACK_HEIGHT * scopesProgress.value.coerceIn(0f, 1f) else 0f
        navigationSearchContentTop(top, searchP, if (isLarge) largeHeaderHeight else 0f,
            stackedSearch, minShrink, scopeBand)
    })
    val contentBottom by rememberUpdatedState({
        if (!hasBottomBar) 0f
        else if (adjustSafeArea) (baseBottomClearance - (BLAZE_TAB_BAR_BOTTOM_GAP + BAR_PLATTER_HEIGHT) * bottomMinProgress)
            .coerceAtLeast(if (keyboard > 0f) 0f else bottomInset)
        else baseBottomClearance
    })
    val edgeHeight by rememberUpdatedState({
        val minShrink = if (adjustSafeArea) BLAZE_NAVIGATION_BAR_HEIGHT * topMinProgress else 0f
        val baseTop = if (stackedSearch) top + BLAZE_NAVIGATION_BAR_HEIGHT else navigationContentTop(top, search?.progress ?: 0f)
        (baseTop - minShrink).coerceAtLeast(top)
    })
    val edgeBand = { (if (isLarge && !largeCollapsed || attached.topEdge == GlassTopEdge.StatusBar) top else edgeHeight()).dp }
    val side by rememberUpdatedState(horizontalSafeArea())
    val padding = remember { NavigationContentPadding({ contentTop() }, { contentBottom() }, { side }) }
    val indicatorBars = remember { ScrollIndicatorBars({ edgeHeight() }, { contentBottom() }) }
    val accent = if (dark) Color(0, 145, 255) else Color(0, 136, 255)
    val barSpec = HostedNavigationBarSpec(
        title = navigationTitle,
        topDp = top,
        leadingGroups = bar.leadingGroups,
        principal = bar.principal,
        trailing = bar.trailing,
        visible = !focused,
        titleAlpha = if (isLarge) inlineTitleReveal.value else 1f,
        subtitleAlpha = if (isLarge) inlineSubtitleReveal.value else 1f,
        backdrop = page,
        dark = dark,
        accent = accent,
        atTop = !scrolled,
        subtitle = subtitleText,
        titleAlignment = titleAlignment,
        overflowMenu = effectiveOverflowMenu,
        minimizationProgress = topMinProgress,
        titleMenu = item.titleMenu,
    )
    if (slot != null) {
        SideEffect { slot.set(barSpec) }
        DisposableEffect(slot) { onDispose { slot.clear() } }
    }
    CompositionLocalProvider(LocalGlassBackdrop provides page, LocalNavigationBarSlot provides null,
        LocalGlassNavigationItem provides item, LocalStackPageItem provides null,
        LocalConsumedNavigationInsets provides null,
        LocalBlazeEditMode provides item.editMode,
        LocalPickerPagePush provides { request -> pickerPage = request }) {
        val insetObserver = if (usesAutomaticTop && stackInsets == null) {
            Modifier.trackConsumedNavigationInsets(ownInsets, systemInsets, automaticTopPx)
        } else Modifier
        Box(Modifier.fillSheetViewport().then(modifier).then(insetObserver).fillMaxSize()) {
            Box(Modifier.fillMaxSize()
                .nestedScroll(tracker).nestedScroll(gestureTracker).glassScrollProbe(probe) { activeScroll == null }
                .then(if (slot != null && !inSheet) Modifier.unbufferedWhileMoving(page, slot) else Modifier)
                .glassPageSource(page, background, edge, edgeBand, dark) { attached.topEdge }) {
                Box(Modifier.fillMaxSize().glassBackdropSource(background)) { (containerBackground ?: { BlazeNavigationStackDefaults.ContainerBackground() })() }
                Box(Modifier.fillMaxSize().padding(bottom = (keyboard + if (keyboardBarShown) KEYBOARD_BAR_HEIGHT else 0f).dp)) {
                    CompositionLocalProvider(LocalGlassScrollObserver provides observer, LocalGlassContentPadding provides padding,
                        LocalTabBarBottomClearance provides tabClearance, LocalScrollIndicatorBars provides indicatorBars,
                        LocalScrollDetents provides detents,
                        LocalTopSearchProgress provides if (stackedSearch) (search?.progress ?: 0f).coerceIn(0f, 1f) else 0f,
                        LocalOverscrollFactory provides pullReporter.takeIf { baseOverscroll != null }) {
                        Box(Modifier.fillMaxSize()) {
                            Box(
                                Modifier.fillMaxSize()
                                    .then(if (suggestionsVisible) Modifier.semantics { hideFromAccessibility() } else Modifier),
                            ) {
                                content(padding)
                            }
                            val state = searchable
                            if (suggestionsVisible && suggestionsSnapshot.value.isNotEmpty() && state != null) {
                                CompositionLocalProvider(LocalGlassScrollObserver provides coverObserver) { Box(
                                    Modifier.fillMaxSize().pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                event.changes.forEach { it.consume() }
                                            }
                                        }
                                    },
                                ) {
                                    GlassSearchSuggestionsList(
                                        entries = suggestionsSnapshot.value,
                                        dark = dark,
                                        modifier = Modifier.fillMaxSize()
                                            .padding(top = contentTop().dp, start = side.dp, end = side.dp)
                                            .graphicsLayer { alpha = state.progress.coerceIn(0f, 1f) },
                                        bottomPadding = (if (stackedSearch) contentBottom() else floatingSearchSuggestionsBottomPadding(
                                            maxOf(contentBottom(), if (keyboard > 0f) 0f else bottomInset),
                                            floatingSearchTabClearance, imeShown, bottomInset,
                                        )).dp,
                                        onSelect = { entry ->
                                            dismissedCompletion = entry.completion
                                            dismissedSuggestionCompletion = entry.completion
                                            state.selectSearchCompletion(entry.completion)
                                        },
                                    )
                                } }
                            }
                        }
                    }
                }
                val searchFade = if (stackedSearch) (1f - (search?.progress ?: 0f) * 2f).coerceIn(0f, 1f) else if (focused) 0f else 1f
                if (isLarge && largeTitleAlpha.value * searchFade > 0.001f) {
                    Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(20.dp.roundToPx(),
                        (top + BLAZE_NAVIGATION_BAR_HEIGHT - scrollOffsetDp.coerceAtLeast(0f) + overscrollDp).dp.roundToPx()) }.graphicsLayer { alpha = largeTitleAlpha.value * searchFade }) {
                        if (subtitleText == null) {
                            BasicText(navigationTitle, Modifier.offset(y = LARGE_TITLE_TOP.dp),
                                style = BlazeTextStyle.LargeTitle.textStyle(if (dark) Color.White else Color.Black, bold)
                                    .copy(fontWeight = FontWeight.Bold),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            Box(Modifier.offset(y = (LARGE_TITLE_TOP + LARGE_TITLE_SUBTITLE_SHIFT).dp)) {
                                BasicText(navigationTitle,
                                    style = BlazeTextStyle.LargeTitle.textStyle(if (dark) Color.White else Color.Black, bold)
                                        .copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                BasicText(subtitleText, Modifier.offset(y = LARGE_SUBTITLE_OFFSET.dp),
                                    style = BlazeTextStyle.Caption2.textStyle(GlassListColors.secondaryLabel(dark), bold),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            if (slot == null) {
                GlassNavigationBarImpl(
                    title = navigationTitle,
                    modifier = Modifier.offset(y = top.dp),
                    leadingGroups = bar.leadingGroups,
                    principal = bar.principal,
                    trailing = bar.trailing,
                    visible = !focused,
                    titleAlpha = if (isLarge) inlineTitleReveal.value else 1f,
                    subtitleAlpha = if (isLarge) inlineSubtitleReveal.value else 1f,
                    backdrop = LocalHostedBarBackdrop.current ?: page,
                    dark = dark,
                    accent = accent,
                    subtitle = subtitleText,
                    titleAlignment = titleAlignment,
                    overflowMenu = effectiveOverflowMenu,
                    minimizationProgress = topMinProgress,
                    titleMenu = item.titleMenu,
                )
            }
            if (hasBottomBar) {
                GlassBottomToolbar(
                    elements = bar.bottomBar,
                    visible = !focused,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = (BLAZE_TAB_BAR_BOTTOM_GAP + bottomInset).dp),
                    searchState = searchable,
                    searchPrompt = searchPrompt,
                    searchToolbarBehavior = searchToolbarBehavior,
                    minimizationProgress = bottomMinProgress,
                )
            }
            if (keyboardBarShown) {
                Box(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = keyboard.dp)
                        .fillMaxWidth().height(KEYBOARD_BAR_HEIGHT.dp),
                ) {
                    GlassBottomToolbar(
                        elements = bar.keyboardBar,
                        visible = true,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
            if (searchable != null) {
                if (stackedSearch) {
                    GlassStackedSearchBar(
                        state = searchable,
                        topPt = top,
                        restTopPt = { top + BLAZE_NAVIGATION_BAR_HEIGHT + (if (isLarge) largeHeaderHeight else 0f) + overscrollDp },
                        visibleHeightPt = { if ((search?.progress ?: 0f) > 0f && detents.open) STACKED_SEARCH_CONTAINER_HEIGHT else revealDp },
                        sideInsetPt = side,
                        placeholder = searchPrompt,
                        backdrop = page,
                        dark = dark,
                        isTopPage = isTopPage,
                        scopeBarShown = scopeBarShown,
                    )
                } else {
                    GlassSearchFieldImpl(
                        state = searchable,
                        placeholder = searchPrompt,
                        searchToolbarBehavior = searchToolbarBehavior,
                        hideWhenInactive = bar.searchPlacement != null,
                        scopeBarShown = scopeBarShown,
                        systemButtons = bottomInset,
                    )
                }
            }
            if (scopesBinding != null && scopeBarShown) {
                val p = scopesProgress.value.coerceIn(0f, 1f)
                val barTop = if (stackedSearch) top + STACKED_SEARCH_FIELD_HEIGHT + SCOPE_STACKED_GAP else top
                Box(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = (16f + side).dp)
                        .offset(y = barTop.dp)
                        .height((SCOPE_TRACK_HEIGHT * p).dp)
                        .clipToBounds()
                        .graphicsLayer { alpha = p },
                ) {
                    GlassSearchScopeBar(
                        entries = scopesBinding.entries,
                        selectedIndex = scopesBinding.selectedIndex,
                        onSelect = { entry -> item.searchScopes === scopesBinding && scopesVisible && scopesBinding.onSelect(entry) },
                        dark = dark,
                    )
                }
            }
            PickerPageOverlay(pickerPage) { pickerPage = null }
        }
    }
}

internal fun navigationContentTop(top: Float, progress: Float): Float = top + BLAZE_NAVIGATION_BAR_HEIGHT * (1f - progress)

internal fun navigationSearchContentTop(top: Float, progress: Float, largeHeader: Float,
    stacked: Boolean, minShrink: Float, scopeBand: Float): Float {
    val bounded = progress.coerceIn(0f, 1f)
    val bar = if (stacked) top + BLAZE_NAVIGATION_BAR_HEIGHT else navigationContentTop(top, bounded)
    return (bar - minShrink).coerceAtLeast(top) + largeHeader * (1f - bounded) + scopeBand
}

@Stable
private class NavigationContentPadding(val top: () -> Float, val bottom: () -> Float = { 0f }, val side: () -> Float = { 0f }) : PaddingValues {
    override fun calculateTopPadding(): Dp = top().dp
    override fun calculateBottomPadding(): Dp = bottom().dp
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = side().dp
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = side().dp
}

private fun Modifier.unbufferedWhileMoving(page: GlassBackdrop, slot: NavigationBarSlot): Modifier = drawWithContent {
    page.layer.compositingStrategy = if (slot.pagesMoving.value) androidx.compose.ui.graphics.layer.CompositingStrategy.Auto
        else androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
    drawContent()
}

private class OverscrollPullReporter(private val base: OverscrollFactory?, private val density: androidx.compose.ui.unit.Density) : OverscrollFactory {
    override fun equals(other: Any?) = other === this
    override fun hashCode() = System.identityHashCode(this)
    private val effects = mutableStateListOf<java.lang.ref.WeakReference<BlazeOverscrollEffect>>()
    override fun createOverscrollEffect(): OverscrollEffect {
        val effect = base?.createOverscrollEffect() ?: BlazeOverscrollEffect(density)
        if (effect is BlazeOverscrollEffect) {
            effects.removeAll { it.get() == null }
            effects += java.lang.ref.WeakReference(effect)
        }
        return effect
    }
    fun pullPt(): Float = effects.firstNotNullOfOrNull { ref -> ref.get()?.overscrollYPt?.takeIf { it != 0f } } ?: 0f
}
