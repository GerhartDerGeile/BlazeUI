package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * ```
 * BlazeGridItem.flexible(spacing = 2.dp)            // .flexible() — the default size
 * BlazeGridItem.fixed(80.dp, spacing = 2.dp)        // .fixed(80)
 * BlazeGridItem.adaptive(minimum = 80.dp)           // .adaptive(minimum: 80)
 * ```
 *
 * [spacing] is the distance to the next track; `null` takes the grid's default distance (see [GlassGridMath]).
 * [alignment] places an item inside its cell; `null` centres it. Negative sizes and spacings clamp to 0.
 */
class BlazeGridItem internal constructor(
    internal val size: GlassGridItemSize,
    val spacing: Dp?,
    val alignment: Alignment?,
) {
    companion object {
        /** A track of exactly [size]. */
        fun fixed(size: Dp, spacing: Dp? = null, alignment: Alignment? = null): BlazeGridItem =
            BlazeGridItem(
                GlassGridItemSize.Fixed(size.coerceAtLeast(0.dp)), spacing, alignment)

        /**
         * A track sharing the free width/height equally with the other flexible tracks, clamped between [minimum] and
         * [maximum].
         */
        fun flexible(
            minimum: Dp = 10.dp,
            maximum: Dp = Dp.Infinity,
            spacing: Dp? = null,
            alignment: Alignment? = null,
        ): BlazeGridItem = BlazeGridItem(
            GlassGridItemSize.Flexible(minimum.coerceAtLeast(0.dp), maximum), spacing, alignment)

        /**
         * As many minimum-sized tracks as fit in place of one flexible track: they widen towards [maximum] as the space
         * allows.
         */
        fun adaptive(
            minimum: Dp,
            maximum: Dp = Dp.Infinity,
            spacing: Dp? = null,
            alignment: Alignment? = null,
        ): BlazeGridItem = BlazeGridItem(
            GlassGridItemSize.Adaptive(minimum.coerceAtLeast(0.dp), maximum), spacing, alignment)
    }
}

internal sealed interface GlassGridItemSize {
    data class Fixed(val size: Dp) : GlassGridItemSize
    data class Flexible(val minimum: Dp, val maximum: Dp) : GlassGridItemSize
    data class Adaptive(val minimum: Dp, val maximum: Dp) : GlassGridItemSize
}

internal data class GlassExpandedTrack(val size: Dp, val alignment: Alignment?, val gapAfter: Dp)

internal object GlassGridMath {
    val DEFAULT_SPACING: Dp = LazyStackMath.DEFAULT_SPACING

    fun resolveSpacing(spacing: Dp?): Dp = LazyStackMath.resolveSpacing(spacing)

    private data class TrackSpec(
        val base: Float,
        val maximum: Float,
        val stretchable: Boolean,
        val alignment: Alignment?,
        val gapAfter: Float,
    )

    fun expandedTracks(available: Dp, items: List<BlazeGridItem>): List<GlassExpandedTrack> {
        matchingAdaptiveTracks(available, items)?.let { return it }
        mixedAdaptiveTracks(available.value, items)?.let { return it }
        val specs = mutableListOf<TrackSpec>()
        for ((index, item) in items.withIndex()) {
            val gap = resolveSpacing(item.spacing).value
            when (val size = item.size) {
                is GlassGridItemSize.Fixed -> specs += TrackSpec(
                    size.size.value, size.size.value, stretchable = false, item.alignment, gap)
                is GlassGridItemSize.Flexible -> specs += TrackSpec(
                    size.minimum.value, size.maximum.value, stretchable = true, item.alignment, gap)
                is GlassGridItemSize.Adaptive -> repeat(
                    adaptiveCount(available.value, index, items)) {
                    specs += TrackSpec(
                        size.minimum.value, size.maximum.value, stretchable = true,
                        item.alignment, gap)
                }
            }
        }
        if (specs.isEmpty()) return emptyList()
        val widths = FloatArray(specs.size) { specs[it].base }
        val gapsTotal = (0 until specs.size - 1).sumOf { specs[it].gapAfter.toDouble() }.toFloat()
        if (available != Dp.Infinity) {
            var remaining = available.value - widths.sum() - gapsTotal
            while (remaining > 0.0001f) {
                val open = specs.indices.filter {
                    specs[it].stretchable && widths[it] < specs[it].maximum - 0.0001f
                }
                if (open.isEmpty()) break
                val share = remaining / open.size
                var used = 0f
                for (i in open) {
                    val add = minOf(share, specs[i].maximum - widths[i])
                    widths[i] += add
                    used += add
                }
                remaining -= used
                if (used <= 0.0001f) break
            }
        }
        return specs.mapIndexed { index, spec ->
            GlassExpandedTrack(widths[index].dp, spec.alignment, spec.gapAfter.dp)
        }
    }

    private fun matchingAdaptiveTracks(available: Dp, items: List<BlazeGridItem>): List<GlassExpandedTrack>? {
        if (items.size < 2 || !available.value.isFinite()) return null
        val first = items.first()
        val size = first.size as? GlassGridItemSize.Adaptive ?: return null
        val gap = resolveSpacing(first.spacing)
        if (items.any { it.size != size || resolveSpacing(it.spacing) != gap }) return null

        val minimum = size.minimum.value.toDouble()
        val maximum = size.maximum.value.toDouble()
        val spacing = gap.value.toDouble()
        val stride = minimum + spacing
        if (!stride.isFinite() || stride <= 0.0 || maximum.isNaN()) return null
        val budget = (available.value.toDouble() - (items.size - 1) * spacing) / items.size
        val count = kotlin.math.floor((budget + spacing) / stride).toInt().coerceIn(1, 4096)
        val lane = ((budget - (count - 1) * spacing) / count)
            .coerceIn(minimum, maximum.coerceAtLeast(minimum)).toFloat().dp
        return items.flatMap { item ->
            List(count) { GlassExpandedTrack(lane, item.alignment, gap) }
        }
    }

    private fun mixedAdaptiveTracks(
        available: Float,
        items: List<BlazeGridItem>,
    ): List<GlassExpandedTrack>? {
        if (!available.isFinite() || items.count { it.size is GlassGridItemSize.Adaptive } < 2) return null
        val spacing = items.map { resolveSpacing(it.spacing) }
        val minima = items.map { item ->
            when (val size = item.size) {
                is GlassGridItemSize.Fixed -> size.size
                is GlassGridItemSize.Flexible -> size.minimum
                is GlassGridItemSize.Adaptive -> size.minimum
            }.value.toDouble()
        }
        if (minima.any { !it.isFinite() } || spacing.any { !it.value.isFinite() } ||
            items.any {
                when (val size = it.size) {
                    is GlassGridItemSize.Fixed -> false
                    is GlassGridItemSize.Flexible -> size.maximum.value.isNaN()
                    is GlassGridItemSize.Adaptive -> size.maximum.value.isNaN()
                }
            }
        ) return null

        var remaining = available.toDouble() - spacing.dropLast(1).sumOf { it.value.toDouble() }
        var laterMinimums = 0.0
        var openSlots = 0
        for (i in items.indices) {
            if (items[i].size is GlassGridItemSize.Fixed) {
                remaining -= minima[i]
            } else {
                laterMinimums += minima[i]
                openSlots++
            }
        }
        return buildList {
            for ((i, item) in items.withIndex()) {
                val minimum = minima[i]
                val gap = spacing[i]
                val used = when (val size = item.size) {
                    is GlassGridItemSize.Fixed -> {
                        add(GlassExpandedTrack(size.size, item.alignment, gap))
                        continue
                    }
                    is GlassGridItemSize.Flexible -> {
                        laterMinimums -= minimum
                        val lane = minOf(remaining / openSlots, remaining - laterMinimums)
                            .coerceIn(minimum, size.maximum.value.toDouble().coerceAtLeast(minimum))
                        add(GlassExpandedTrack(lane.toFloat().dp, item.alignment, gap))
                        lane
                    }
                    is GlassGridItemSize.Adaptive -> {
                        laterMinimums -= minimum
                        val budget = minOf(remaining / openSlots, remaining - laterMinimums)
                            .coerceAtLeast(minimum)
                        val gapValue = gap.value.toDouble()
                        val stride = minimum + gapValue
                        val count = if (stride > 0.0) {
                            kotlin.math.floor((budget + gapValue) / stride).toInt().coerceIn(1, 4096)
                        } else 1
                        val extraGaps = (count - 1) * gapValue
                        val lane = ((budget - extraGaps) / count)
                            .coerceIn(minimum, size.maximum.value.toDouble().coerceAtLeast(minimum))
                        repeat(count) { add(GlassExpandedTrack(lane.toFloat().dp, item.alignment, gap)) }
                        count * lane + extraGaps
                    }
                }
                openSlots--
                remaining -= used
            }
        }
    }

    private fun adaptiveCount(available: Float, slot: Int, items: List<BlazeGridItem>): Int {
        if (available.isInfinite()) return 1
        fun totalMin(count: Int): Float {
            var total = 0f
            var tracksLeft = 0
            for (i in items.indices) {
                val copies = if (i == slot) count else 1
                tracksLeft += copies
            }
            var placed = 0
            for ((i, other) in items.withIndex()) {
                val copies = if (i == slot) count else 1
                val base = when (val size = other.size) {
                    is GlassGridItemSize.Fixed -> size.size.value
                    is GlassGridItemSize.Flexible -> size.minimum.value
                    is GlassGridItemSize.Adaptive -> size.minimum.value
                }
                val gap = resolveSpacing(other.spacing).value
                repeat(copies) {
                    placed++
                    total += base
                    if (placed < tracksLeft) total += gap
                }
            }
            return total
        }
        var count = 1
        while (count < 4096 && totalMin(count + 1) <= available + 0.001f) count++
        return count
    }

    fun laneGapKey(gapsPx: IntArray): List<Int> = gapsPx.toList()

    fun lanePositions(sizesPx: IntArray, gapsPx: IntArray): IntArray {
        val out = IntArray(sizesPx.size)
        var cursor = 0
        for (i in sizesPx.indices) {
            out[i] = cursor
            cursor += sizesPx[i] + if (i < gapsPx.size) gapsPx[i] else 0
        }
        return out
    }

    fun leftover(available: Dp, tracks: List<GlassExpandedTrack>): Dp {
        if (available == Dp.Infinity || tracks.isEmpty()) return 0.dp
        val used = tracks.sumOf { it.size.value.toDouble() } +
            (0 until tracks.size - 1).sumOf { tracks[it].gapAfter.value.toDouble() }
        return (available.value.toDouble() - used).coerceAtLeast(0.0).toFloat().dp
    }
}

internal data class GridTrackCells(private val sizesPx: List<Int>) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> = sizesPx
}

internal class GridLaneHorizontalArrangement(private val gapsPx: IntArray) : Arrangement.Horizontal {
    override fun Density.arrange(
        totalSize: Int,
        sizes: IntArray,
        layoutDirection: LayoutDirection,
        outPositions: IntArray,
    ) {
        val positions = GlassGridMath.lanePositions(sizes, gapsPx)
        if (layoutDirection == LayoutDirection.Rtl) {
            val lanesTotal = sizes.sum() + gapsPx.sum()
            for (i in positions.indices) outPositions[i] = lanesTotal - positions[i] - sizes[i]
        } else {
            positions.copyInto(outPositions)
        }
    }
}

internal class GridLaneVerticalArrangement(private val gapsPx: IntArray) : Arrangement.Vertical {
    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        GlassGridMath.lanePositions(sizes, gapsPx).copyInto(outPositions)
    }
}

/**
 * The items of a [BlazeLazyVGrid]/[BlazeLazyHGrid], written like SwiftUI's grid content: one [item] per cell in fill
 * order, usually in a loop over the app's data with the data's identity as [key]. Only the cells on screen are
 * composed, as SwiftUI creates grid child views "only when SwiftUI needs to display them"; how far past the viewport
 * SwiftUI prefetches is not in the SDK or documentation and is not reproduced here.
 */
class BlazeLazyGridScope internal constructor() {
    internal val items = mutableListOf<GlassLazyItemSpec>()

    /**
     * One cell with [content]. [key] identifies the cell across changes, like `ForEach`'s id;
     * [modifier] is applied to the cell's content box. [contentType] only guides Compose's reuse
     * of compositions (SwiftUI has no counterpart).
     */
    fun item(
        key: Any? = null,
        modifier: Modifier = Modifier,
        contentType: Any? = null,
        content: @Composable () -> Unit,
    ) {
        items += GlassLazyItemSpec(key, modifier, contentType, content)
    }
}

internal data class LazyGridCell(val index: Int, val key: Any?, val line: Int, val offsetPx: Int, val sizePx: Int)

internal fun gridLines(cells: List<LazyGridCell>): List<LazyAxisLine> =
    cells.filter { it.line >= 0 }.groupBy { it.line }.map { (line, row) ->
        LazyAxisLine(line, row.minBy { it.index }.key, row.minOf { it.offsetPx }, row.maxOf { it.sizePx })
    }.sortedBy { it.index }

internal fun gridTrackCount(cells: List<LazyGridCell>): Int {
    val later = cells.filter { it.line > 0 }.minByOrNull { it.index }
    return (if (later != null) later.index / later.line else cells.count { it.line == 0 }).coerceAtLeast(1)
}

internal class LazyGridScrollSource(
    override val state: androidx.compose.foundation.lazy.grid.LazyGridState,
    overscroll: BlazeOverscrollEffect? = null,
) : LazyScrollSource(overscroll) {
    override val orientation get() = state.layoutInfo.orientation
    override val firstLine get() = state.firstVisibleItemIndex / gridTrackCount(cells())
    override val firstLineScrollPx get() = state.firstVisibleItemScrollOffset

    private fun cells(): List<LazyGridCell> {
        val info = state.layoutInfo
        val vertical = info.orientation == Orientation.Vertical
        return info.visibleItemsInfo.map {
            if (vertical) LazyGridCell(it.index, it.key, it.row, it.offset.y, it.size.height)
            else LazyGridCell(it.index, it.key, it.column, it.offset.x, it.size.width)
        }
    }

    override fun readLayout(): LazyAxisLayout {
        val info = state.layoutInfo
        val cells = cells()
        val tracks = gridTrackCount(cells)
        return LazyAxisLayout((info.totalItemsCount + tracks - 1) / tracks, info.mainAxisItemSpacing,
            if (info.orientation == Orientation.Vertical) info.viewportSize.height else info.viewportSize.width,
            info.beforeContentPadding, info.afterContentPadding, gridLines(cells))
    }

    override suspend fun scrollToLine(line: Int) = state.scrollToItem(line * gridTrackCount(cells()), 0)
    override fun requestScrollToLine(line: Int, offsetPx: Int) =
        state.requestScrollToItem(line * gridTrackCount(cells()), offsetPx)
    override fun snapToLine(scroll: androidx.compose.foundation.gestures.ScrollScope, line: Int, offsetPx: Int) =
        androidx.compose.foundation.lazy.grid.LazyLayoutScrollScope(state, scroll).snapToItem(line * gridTrackCount(cells()), offsetPx)
}

/**
 * Only the cells on screen are composed, so a grid of thousands of photos starts and scrolls like a short one, as with
 * [BlazeList].
 *
 * [alignment] is where the tracks stand inside the grid's width when they do not fill it; [spacing] is the distance
 * between rows, `null` the grid's default (see [GlassGridMath]). The tracks' own distances are each
 * [BlazeGridItem.spacing]. The host needs a bounded width (a page, a `weight` or a fixed width) to resolve flexible and
 * adaptive tracks against, as a lazy list needs a bounded height.
 *
 * As on [BlazeLazyVStack] the host keeps the bars' room (`LocalGlassContentPadding` plus the tab bar's clearance)
 * inside itself, and the modifiers that act on the scroll position are wired through the same helpers as on the other
 * hosts — [Modifier.contentMargins], [Modifier.scrollTargetBehavior] (the host is its own target layout, by rows),
 * [Modifier.refreshable], [Modifier.scrollPosition] and [BlazeScrollViewReader] (both find a cell by its `key` and move
 * by rows) — but they have NOT been driven at this host on a device yet.
 *
 * Tracks of differing widths each get a lane of their own width ([GridTrackCells]).
 * Needs a [BlazeUI] host.
 */
@Composable
fun BlazeLazyVGrid(
    modifier: Modifier = Modifier,
    columns: List<BlazeGridItem>,
    alignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    spacing: Dp? = null,
    content: BlazeLazyGridScope.() -> Unit,
) {
    val items = BlazeLazyGridScope().apply(content).items
    val state = rememberLazyGridState()
    val overscroll = rememberBlazeOverscrollEffect(state)
    val scrollBehavior = resolveScrollTargetBehavior(modifier)
    val fling = rememberBlazeFlingBehavior(overscroll,
        if (scrollBehavior != null) BlazeScrollDecelerationRate.Fast else BlazeScrollDecelerationRate.Normal)
    val density = LocalDensity.current.density
    val source = checkNotNull(overscroll.lazySource)
    overscroll.scrollTargetProvider = scrollBehavior?.let { scrollTargetProviderForLazy(it, source, density) }
    val refreshAction = refreshableActionOf(modifier)
    val refreshHold = remember { Animatable(0f) }
    var heightPx by remember { mutableIntStateOf(0) }
    val shownPt = if (refreshAction != null) overscroll.overscrollYPt else 0f
    val viewportPt = if (heightPx > 0) heightPx / density else 0f
    val refreshing = refreshOnRelease(refreshAction, refreshHold, state.interactionSource,
        overscroll, scrolledAway = { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0 },
        compensate = { removedPt -> state.scroll { scrollBy(removedPt * density) } })
    val bars = LocalGlassContentPadding.current
    val tabBarClearance = LocalTabBarBottomClearance.current
    val direction = LocalLayoutDirection.current
    val margins = scrollContentMarginsOf(modifier)
    val barsStart = bars?.calculateStartPadding(direction) ?: 0.dp
    val barsEnd = bars?.calculateEndPadding(direction) ?: 0.dp
    if (columns.isEmpty()) {
        Box(Modifier.fillSheetViewport().then(modifier).fillMaxSize())
        return
    }
    BoxWithConstraints(Modifier.fillSheetViewport().then(modifier).fillMaxSize()) {
        val horizontalRoom = barsStart + barsEnd + margins.leading + margins.trailing
        val available = if (maxWidth == Dp.Infinity) maxWidth else (maxWidth - horizontalRoom).coerceAtLeast(0.dp)
        val tracks = GlassGridMath.expandedTracks(available, columns)
        val leftover = GlassGridMath.leftover(available, tracks)
        val alignPad = when (alignment) {
            Alignment.Start -> 0.dp
            Alignment.End -> leftover
            else -> leftover / 2
        }
        val gapsPx = IntArray(tracks.size - 1) { (tracks[it].gapAfter.value * density).toInt() }
        val sizesPx = IntArray(tracks.size) { (tracks[it].size.value * density).toInt() }
        val arrangement = remember(GlassGridMath.laneGapKey(gapsPx), tracks.size, density) { GridLaneHorizontalArrangement(gapsPx) }
        LazyItemsScrollTargets(modifier, source, items, tracks.size, margins.top)
        val lazyPadding = PaddingValues(
            start = barsStart + margins.leading + alignPad,
            top = (bars?.calculateTopPadding() ?: 0.dp) + margins.top + refreshHold.value.dp,
            end = barsEnd + margins.trailing,
            bottom = (bars?.calculateBottomPadding() ?: 0.dp) + tabBarClearance.dp + margins.bottom,
        )
        LazyVerticalGrid(
            columns = GridTrackCells(sizesPx.asList()),
            modifier = Modifier.fillMaxSize()
                .shieldFromScrollHost()
                .onSizeChanged { heightPx = it.height }
                .glassScrollIndicator(source),
            state = state,
            contentPadding = lazyPadding,
            horizontalArrangement = arrangement,
            verticalArrangement = Arrangement.spacedBy(GlassGridMath.resolveSpacing(spacing)),
            flingBehavior = fling,
            overscrollEffect = overscroll,
        ) {
            items.forEachIndexed { index, spec ->
                item(key = lazyKey(spec.key ?: "lazy-grid-$index"), contentType = spec.contentType) {
                    val track = tracks[index % tracks.size]
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                        Box(
                            Modifier.width(track.size).fillMaxHeight(),
                            contentAlignment = track.alignment ?: Alignment.Center,
                        ) {
                            Box(spec.modifier) { spec.content() }
                        }
                    }
                }
            }
        }
        if (refreshAction != null) RefreshIndicator(shownPt, viewportPt, refreshHold.value, refreshing, isBlazeDark())
    }
}

/**
 * As a shelf it usually stands inside a vertical page: a horizontal lazy grid takes its width from its items there, so
 * unlike the vertical host it needs no bounded width of its own; its height resolves the row tracks (fixed rows need
 * none, flexible/adaptive rows a bounded height).
 *
 * [alignment] is where the row tracks stand inside the grid's height when they do not fill it; [spacing] is the
 * distance between columns, `null` the grid's default. The tracks' own distances are each [BlazeGridItem.spacing]
 * (between rows).
 *
 * [Modifier.contentMargins], [Modifier.scrollTargetBehavior], [Modifier.scrollPosition] and [BlazeScrollViewReader] are
 * wired as on [BlazeLazyVGrid], by columns and with the anchor's horizontal part (there: not yet verified on a device
 * at this host); [Modifier.refreshable] does not apply (it pulls vertically). Needs a [BlazeUI] host.
 */
@Composable
fun BlazeLazyHGrid(
    modifier: Modifier = Modifier,
    rows: List<BlazeGridItem>,
    alignment: Alignment.Vertical = Alignment.CenterVertically,
    spacing: Dp? = null,
    content: BlazeLazyGridScope.() -> Unit,
) {
    val items = BlazeLazyGridScope().apply(content).items
    val state = rememberLazyGridState()
    val overscroll = rememberBlazeOverscrollEffect(
        scrollState = state, orientation = Orientation.Horizontal)
    val scrollBehavior = resolveScrollTargetBehavior(modifier)
    val fling = rememberBlazeFlingBehavior(overscroll,
        if (scrollBehavior != null) BlazeScrollDecelerationRate.Fast else BlazeScrollDecelerationRate.Normal)
    val density = LocalDensity.current.density
    val source = checkNotNull(overscroll.lazySource)
    overscroll.scrollTargetProvider = scrollBehavior?.let { scrollTargetProviderForLazy(it, source, density) }
    val margins = scrollContentMarginsOf(modifier)
    if (rows.isEmpty()) {
        Box(Modifier.then(modifier))
        return
    }
    BoxWithConstraints(Modifier.then(modifier)) {
        val verticalRoom = margins.top + margins.bottom
        val available = if (maxHeight == Dp.Infinity) maxHeight else (maxHeight - verticalRoom).coerceAtLeast(0.dp)
        val tracks = GlassGridMath.expandedTracks(available, rows)
        val leftover = GlassGridMath.leftover(available, tracks)
        val alignPad = when (alignment) {
            Alignment.Top -> 0.dp
            Alignment.Bottom -> leftover
            else -> leftover / 2
        }
        val gapsPx = IntArray(tracks.size - 1) { (tracks[it].gapAfter.value * density).toInt() }
        val sizesPx = IntArray(tracks.size) { (tracks[it].size.value * density).toInt() }
        val arrangement = remember(GlassGridMath.laneGapKey(gapsPx), tracks.size, density) { GridLaneVerticalArrangement(gapsPx) }
        LazyItemsScrollTargets(modifier, source, items, tracks.size, 0.dp)
        val lazyPadding = PaddingValues(
            start = margins.leading, top = margins.top + alignPad,
            end = margins.trailing, bottom = margins.bottom,
        )
        val openHeight = if (maxHeight != Dp.Infinity) Modifier
            else Modifier.height(((sizesPx.sum() + gapsPx.sum()) / density).dp + verticalRoom)
        LazyHorizontalGrid(
            rows = GridTrackCells(sizesPx.asList()),
            modifier = openHeight.shieldFromScrollHost(),
            state = state,
            contentPadding = lazyPadding,
            verticalArrangement = arrangement,
            horizontalArrangement = Arrangement.spacedBy(GlassGridMath.resolveSpacing(spacing)),
            flingBehavior = fling,
            overscrollEffect = overscroll,
        ) {
            items.forEachIndexed { index, spec ->
                item(key = lazyKey(spec.key ?: "lazy-grid-$index"), contentType = spec.contentType) {
                    val track = tracks[index % tracks.size]
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Box(
                            Modifier.height(track.size).fillMaxWidth(),
                            contentAlignment = track.alignment ?: Alignment.Center,
                        ) {
                            Box(spec.modifier) { spec.content() }
                        }
                    }
                }
            }
        }
    }
}
