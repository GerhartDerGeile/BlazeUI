package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Scrolls the lists inside a [BlazeScrollViewReader] to a row, as SwiftUI's `ScrollViewProxy`. A row is found by its key
 * (`item(key = …)`, `NavigationLink(value = …)`), as SwiftUI finds a view by its `.id(…)` or `ForEach` id.
 */
@Stable
class BlazeScrollViewProxy internal constructor(private val scope: CoroutineScope) {
    private val targets = mutableListOf<ScrollViewTarget>()

    internal fun register(target: ScrollViewTarget): () -> Unit {
        targets += target
        return { targets -= target }
    }

    /**
     * SwiftUI's `scrollTo(_:anchor)`: scrolls every list inside the reader that has a row with key [id]. [anchor]
     * [BlazeUnitPoint.top] puts the row's top at the top of the visible area (below the bars), [BlazeUnitPoint.center]
     * its middle in the middle, [BlazeUnitPoint.bottom] its bottom at the bottom; `null` scrolls only as far as needed
     * to show it, as SwiftUI does without an anchor. In a horizontal stack or grid [BlazeUnitPoint.leading] and
     * [BlazeUnitPoint.trailing] do the same along the row. Inside [withBlazeAnimation] the list scrolls there with that
     * animation, as on the iPhone; without, it jumps.
     */
    fun scrollTo(id: Any, anchor: BlazeUnitPoint? = null) {
        val animation = GlassTransaction.pending?.animation
        for (target in targets.toList()) {
            val index = target.indexOf(id) ?: continue
            scope.launch { target.scrollTo(index, anchor, animation) }
        }
    }
}

internal interface ScrollViewTarget {
    fun indexOf(id: Any): Int?
    suspend fun scrollTo(index: Int, anchor: BlazeUnitPoint?, animation: BlazeAnimation?)
}

internal val LocalScrollViewProxy = staticCompositionLocalOf<BlazeScrollViewProxy?> { null }

/**
 * SwiftUI's `ScrollViewReader { proxy in … }`: gives [content] a [BlazeScrollViewProxy] that scrolls the [BlazeList]s,
 * [BlazeForm]s, lazy stacks ([BlazeLazyVStack], [BlazeLazyHStack]) and grids ([BlazeLazyVGrid], [BlazeLazyHGrid])
 * inside it.
 */
@Composable
fun BlazeScrollViewReader(content: @Composable (BlazeScrollViewProxy) -> Unit) {
    val scope = rememberCoroutineScope()
    val proxy = remember(scope) { BlazeScrollViewProxy(scope) }
    CompositionLocalProvider(LocalScrollViewProxy provides proxy) { content(proxy) }
}

internal fun anchoredDelta(linePx: Float, sizePx: Float, visibleStartPx: Float, visiblePx: Float, fraction: Float): Float =
    linePx - visibleStartPx - fraction * (visiblePx - sizePx)

internal suspend fun LazyScrollSource.scrollToAnchored(line: Int, anchor: BlazeUnitPoint?, animation: BlazeAnimation?,
    visibleStartPx: Float) {
    val viewport = layout().viewportPx
    val visible = contentAreaPx() - visibleStartPx
    val linePx = { layout().lines.firstOrNull { it.index == line }?.offsetPx?.toFloat() ?: (startOf(line) - offsetPx) }
    val start = linePx() - visibleStartPx
    val fraction = if (anchor != null) ScrollTargetMath.anchorFraction(anchor, orientation) else when {
        start < 0f -> 0f
        start + sizeOf(line) > visible -> 1f
        else -> return
    }
    if (animation != null) {
        val from = offsetPx
        val delta = anchoredDelta(linePx(), sizeOf(line), visibleStartPx, visible, fraction)
        val curve = TargetBasedAnimation(animation.spec(), Float.VectorConverter, 0f, 1f)
        var began = -1L
        var at = from
        while (true) {
            val done = withFrameNanos { now ->
                if (began < 0) began = now
                val played = now - began
                val target = from + delta * curve.getValueFromNanos(played)
                val step = target - at
                if (kotlin.math.abs(step) < viewport) scrubState.dispatchRawDelta(step)
                else lineAt(target).let { (at, rest) -> requestScrollToLine(at, rest) }
                at = target
                curve.isFinishedFromNanos(played)
            }
            if (done) break
        }
    }
    scrollToLine(line)
    val rest = anchoredDelta(linePx(), sizeOf(line), visibleStartPx, visible, fraction)
    if (rest != 0f) scrubState.scrollBy(rest)
}

internal fun lazyVisibleStartPx(
    orientation: Orientation,
    barTopDp: Float,
    marginTopDp: Float,
    beforePaddingPx: Int,
    density: Float,
): Float = if (orientation == Orientation.Horizontal) 0f
else ((barTopDp + marginTopDp) * density - beforePaddingPx).coerceAtMost(0f)

@Composable
internal fun rememberVisibleStart(source: LazyScrollSource, marginTop: Dp): () -> Float {
    val bars = LocalScrollIndicatorBars.current
    val density = LocalDensity.current.density
    return remember(source, bars, density, marginTop) {
        {
            lazyVisibleStartPx(
                orientation = source.orientation,
                barTopDp = bars?.top?.invoke() ?: 0f,
                marginTopDp = marginTop.value,
                beforePaddingPx = source.layout().beforePaddingPx,
                density = density,
            )
        }
    }
}

@Composable
internal fun LazyScrollViewTarget(source: LazyScrollSource, visibleStart: () -> Float, lineOf: (Any) -> Int?) {
    val proxy = LocalScrollViewProxy.current ?: return
    val currentStart = rememberUpdatedState(visibleStart)
    val currentLineOf = rememberUpdatedState(lineOf)
    DisposableEffect(proxy, source) {
        val unregister = proxy.register(object : ScrollViewTarget {
            override fun indexOf(id: Any): Int? = currentLineOf.value(id)
            override suspend fun scrollTo(index: Int, anchor: BlazeUnitPoint?, animation: BlazeAnimation?) =
                source.scrollToAnchored(index, anchor, animation, currentStart.value())
        })
        onDispose { unregister() }
    }
}

@Composable
internal fun LazyScrollPosition(binding: ScrollPositionBinding, source: LazyScrollSource, slots: List<ScrollPositionSlot>,
    visibleStart: () -> Float, lineOf: (Any) -> Int?) {
    val posState = binding.state
    val currentAnchor = rememberUpdatedState(binding.anchor)
    val currentSlots = rememberUpdatedState(slots)
    val currentLineOf = rememberUpdatedState(lineOf)
    val currentStart = rememberUpdatedState(visibleStart)
    val scope = rememberCoroutineScope()
    val job = remember { arrayOfNulls<Job>(1) }
    var starting by remember(source, posState) { mutableStateOf(true) }
    var seenScroll by remember { mutableStateOf(false) }
    LaunchedEffect(source, posState) {
        snapshotFlow { source.isScrollInProgress }.first { it }
        seenScroll = true
    }
    fun drive(id: Any?, animation: BlazeAnimation?) {
        val line = id?.let { currentLineOf.value(it) } ?: return
        job[0]?.cancel()
        job[0] = scope.launch { source.scrollToAnchored(line, currentAnchor.value, animation, currentStart.value()) }
    }
    LaunchedEffect(source, posState) {
        try {
            snapshotFlow { source.layout().lines.isNotEmpty() }.first { it }
            val pending = posState.takePendingRequest()
            if (pending == null) drive(posState.id, null) else drive(pending.id, pending.animation)
        } finally {
            starting = false
        }
        snapshotFlow { posState.externalSeq }.collect {
            if (source.isScrollInProgress) snapshotFlow { source.isScrollInProgress }.first { !it }
            posState.takePendingRequest()?.let { drive(it.id, it.animation) }
        }
    }
    LaunchedEffect(source, posState) {
        @Suppress("UNCHECKED_CAST")
        val typed = posState as BlazeScrollPositionState<Any?>
        snapshotFlow {
            val now = currentSlots.value
            when {
                starting || !seenScroll -> -1
                now.none { it.key != null } -> -2
                else -> {
                    val startPx = currentStart.value()
                    val lines = source.layout().lines
                    ScrollPositionMath.rowAt(now, lines.map { it.index }, lines.map { it.offsetPx - startPx },
                        lines.map { it.sizePx.toFloat() },
                        currentAnchor.value?.let { ScrollTargetMath.anchorFraction(it, source.orientation) },
                        source.contentAreaPx() - startPx)
                }
            }
        }.collect { line ->
            when {
                line >= 0 -> if (typed.id?.let { currentLineOf.value(it) } != line) {
                    typed.writeFromScroll(currentSlots.value.getOrNull(line)?.key)
                }
                line == -2 -> typed.writeFromScroll(null)
            }
        }
    }
}

@Composable
internal fun LazyItemsScrollTargets(modifier: Modifier, source: LazyScrollSource, items: List<GlassLazyItemSpec>,
    tracks: Int, marginTop: Dp) {
    val visibleStart = rememberVisibleStart(source, marginTop)
    val lineOf = { id: Any -> lazyItemLine(items, tracks, id) }
    LazyScrollViewTarget(source, visibleStart, lineOf)
    val binding = scrollPositionOf(modifier) ?: return
    val slots = remember(items, tracks) { lazyItemSlots(items, tracks) }
    LazyScrollPosition(binding, source, slots, visibleStart, lineOf)
}

internal fun lazyItemLine(items: List<GlassLazyItemSpec>, tracks: Int, id: Any): Int? =
    items.indexOfFirst { it.key == id }.takeIf { it >= 0 }?.let { it / tracks }

internal fun lazyItemSlots(items: List<GlassLazyItemSpec>, tracks: Int): List<ScrollPositionSlot> =
    items.chunked(tracks) { line -> ScrollPositionSlot(line.firstNotNullOfOrNull { it.key }, isRow = true) }
