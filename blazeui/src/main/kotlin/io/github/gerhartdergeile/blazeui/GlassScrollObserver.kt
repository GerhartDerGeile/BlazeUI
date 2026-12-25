package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyLayoutScrollScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf

internal enum class GlassTopEdge {
    Bar,
    Soft,
    StatusBar,
}

internal interface GlassScrollSource {
    val offsetPx: Float
    val maxOffsetPx: Float
    val isScrollInProgress: Boolean
    val overscrollYPt: Float get() = 0f
    val revealedTopPt: Float get() = 0f
    val decelerationRemainingPt: Float? get() = null
    val topEdge: GlassTopEdge get() = GlassTopEdge.Bar
    val scrubState: androidx.compose.foundation.gestures.ScrollableState? get() = null
    val scrubOverscroll: BlazeOverscrollEffect? get() = null
}

internal class ScrollStateSource(
    private val state: ScrollState,
    private val overscroll: BlazeOverscrollEffect? = null,
    override val topEdge: GlassTopEdge = GlassTopEdge.Bar,
) : GlassScrollSource {
    override val offsetPx get() = state.value.toFloat()
    override val maxOffsetPx get() = state.maxValue.toFloat()
    override val isScrollInProgress get() = state.isScrollInProgress
    override val overscrollYPt get() = overscroll?.overscrollYPt ?: 0f
    override val revealedTopPt get() = overscroll?.revealedTopPt ?: 0f
    override val decelerationRemainingPt get() = overscroll?.bridge?.flingRemainingPt?.value
    override val scrubState get() = state
    override val scrubOverscroll get() = overscroll
}

internal data class LazyAxisLine(val index: Int, val key: Any?, val offsetPx: Int, val sizePx: Int)

internal data class LazyAxisLayout(
    val lineCount: Int,
    val spacingPx: Int,
    val viewportPx: Int,
    val beforePaddingPx: Int,
    val afterPaddingPx: Int,
    val lines: List<LazyAxisLine>,
)

internal class LazyAxisSizes {
    private var sizes = IntArray(0)
    private var keys = arrayOfNulls<Any>(0)
    private var sumTree = LongArray(1)
    private var countTree = IntArray(1)
    private var knownSum = 0L
    private var sizedCount = 0

    fun learn(lineCount: Int, lines: List<LazyAxisLine>) {
        if (lineCount != sizes.size) {
            val known = lines.filter { it.index in sizes.indices && sizes[it.index] >= 0 }
            resize(lineCount, keep = known.isNotEmpty() && known.all { keys[it.index] == it.key })
        }
        for (line in lines) if (line.index in sizes.indices) {
            keys[line.index] = line.key
            set(line.index, line.sizePx.coerceAtLeast(0))
        }
    }

    private fun resize(lineCount: Int, keep: Boolean) {
        val oldSizes = sizes
        val oldKeys = keys
        sizes = IntArray(lineCount) { -1 }
        keys = arrayOfNulls(lineCount)
        sumTree = LongArray(lineCount + 1)
        countTree = IntArray(lineCount + 1)
        knownSum = 0L
        sizedCount = 0
        if (keep) for (i in 0 until minOf(oldSizes.size, lineCount)) if (oldSizes[i] >= 0) {
            keys[i] = oldKeys[i]
            set(i, oldSizes[i])
        }
    }

    private fun set(index: Int, size: Int) {
        val old = sizes[index]
        if (old == size) return
        sizes[index] = size
        val delta = (size - old.coerceAtLeast(0)).toLong()
        val newlyKnown = if (old < 0) 1 else 0
        knownSum += delta
        sizedCount += (if (size > 0) 1 else 0) - (if (old > 0) 1 else 0)
        var i = index + 1
        while (i <= sizes.size) { sumTree[i] += delta; countTree[i] += newlyKnown; i += i and -i }
    }

    private fun average(): Float = if (sizedCount == 0) 0f else knownSum.toFloat() / sizedCount

    fun size(index: Int): Float {
        val known = if (index in sizes.indices) sizes[index] else -1
        return if (known >= 0) known.toFloat() else average()
    }

    fun before(index: Int, spacingPx: Int): Float {
        var sum = 0L; var known = 0
        var i = index.coerceIn(0, sizes.size)
        while (i > 0) { sum += sumTree[i]; known += countTree[i]; i -= i and -i }
        return sum + (index - known) * average() + index.toFloat() * spacingPx
    }
}

internal abstract class LazyScrollSource(private val overscroll: BlazeOverscrollEffect?) : GlassScrollSource {
    private val sizes = LazyAxisSizes()

    abstract val orientation: Orientation
    protected abstract val state: ScrollableState
    protected abstract fun readLayout(): LazyAxisLayout
    protected abstract val firstLine: Int
    protected abstract val firstLineScrollPx: Int
    abstract suspend fun scrollToLine(line: Int)
    abstract fun requestScrollToLine(line: Int, offsetPx: Int)
    protected abstract fun snapToLine(scroll: ScrollScope, line: Int, offsetPx: Int)

    fun lineAt(targetPx: Float): Pair<Int, Int> {
        var lo = 0; var hi = (layout().lineCount - 1).coerceAtLeast(0)
        while (lo < hi) { val mid = (lo + hi + 1) / 2; if (startOf(mid) <= targetPx) lo = mid else hi = mid - 1 }
        return lo to (targetPx - startOf(lo)).toInt()
    }

    fun moveBy(deltaPx: Float): Float = if (isLong(deltaPx)) jumpBy(deltaPx, ::requestScrollToLine) else state.dispatchRawDelta(deltaPx)

    fun moveBy(scroll: ScrollScope, deltaPx: Float): Float =
        if (isLong(deltaPx)) jumpBy(deltaPx) { line, rest -> snapToLine(scroll, line, rest) } else scroll.scrollBy(deltaPx)

    private fun isLong(deltaPx: Float) = layout().let { it.viewportPx > 0 && it.lineCount > 0 && kotlin.math.abs(deltaPx) >= it.viewportPx }

    private inline fun jumpBy(deltaPx: Float, toLine: (Int, Int) -> Unit): Float {
        val from = offsetPx
        val max = maxOffsetPx
        val target = (from + deltaPx).coerceIn(0f, max)
        if (target >= max) toLine(layout().lineCount - 1, 0) else lineAt(target).let { (line, rest) -> toLine(line, rest) }
        return target - from
    }

    fun layout(): LazyAxisLayout = readLayout().also { sizes.learn(it.lineCount, it.lines) }

    fun startOf(line: Int): Float = sizes.before(line, layout().spacingPx)

    fun sizeOf(line: Int): Float {
        layout()
        return sizes.size(line)
    }

    fun contentAreaPx(): Float = layout().let { it.viewportPx - it.beforePaddingPx - it.afterPaddingPx }.coerceAtLeast(0).toFloat()

    fun offsetPxFor(line: Int, scrollPx: Int): Float = startOf(line) + scrollPx

    fun maxOffsetPxFor(line: Int, scrollPx: Int, canScrollForward: Boolean): Float {
        val offset = offsetPxFor(line, scrollPx)
        if (!canScrollForward) return offset
        val info = layout()
        if (info.lineCount == 0 || info.viewportPx == 0) return Float.POSITIVE_INFINITY
        val content = info.beforePaddingPx + info.afterPaddingPx + sizes.before(info.lineCount, info.spacingPx) - info.spacingPx
        return maxOf(content - info.viewportPx, offset)
    }

    override val offsetPx: Float get() = offsetPxFor(firstLine, firstLineScrollPx)

    override val maxOffsetPx: Float get() = maxOffsetPxFor(firstLine, firstLineScrollPx, state.canScrollForward)

    override val isScrollInProgress get() = state.isScrollInProgress
    override val overscrollYPt get() = overscroll?.overscrollYPt ?: 0f
    override val revealedTopPt get() = overscroll?.revealedTopPt ?: 0f
    override val decelerationRemainingPt get() = overscroll?.bridge?.flingRemainingPt?.value
    override val scrubState: ScrollableState get() = state
    override val scrubOverscroll get() = overscroll
}

internal class LazyListScrollSource(
    override val state: LazyListState,
    overscroll: BlazeOverscrollEffect? = null,
) : LazyScrollSource(overscroll) {
    override val orientation get() = state.layoutInfo.orientation
    override val firstLine get() = state.firstVisibleItemIndex
    override val firstLineScrollPx get() = state.firstVisibleItemScrollOffset

    override fun readLayout(): LazyAxisLayout {
        val info = state.layoutInfo
        return LazyAxisLayout(info.totalItemsCount, info.mainAxisItemSpacing,
            if (info.orientation == Orientation.Vertical) info.viewportSize.height else info.viewportSize.width,
            info.beforeContentPadding, info.afterContentPadding,
            info.visibleItemsInfo.map { LazyAxisLine(it.index, it.key, it.offset, it.size) })
    }

    override suspend fun scrollToLine(line: Int) = state.scrollToItem(line, 0)
    override fun requestScrollToLine(line: Int, offsetPx: Int) = state.requestScrollToItem(line, offsetPx)
    override fun snapToLine(scroll: ScrollScope, line: Int, offsetPx: Int) =
        LazyLayoutScrollScope(state, scroll).snapToItem(line, offsetPx)
}

internal interface GlassScrollObserver {
    fun attach(source: GlassScrollSource): () -> Unit
}

@Stable
internal class AttachedScrollSources {
    private val sources = mutableStateListOf<GlassScrollSource>()
    val current: GlassScrollSource? get() = sources.lastOrNull()
    val topEdge: GlassTopEdge get() = sources.maxOfOrNull { it.topEdge } ?: GlassTopEdge.Bar

    fun attach(source: GlassScrollSource): () -> Unit {
        sources += source
        return {
            val at = sources.indexOfLast { it === source }
            if (at >= 0) sources.removeAt(at)
        }
    }
}

internal fun reportingTo(sources: AttachedScrollSources, parent: GlassScrollObserver?): GlassScrollObserver =
    object : GlassScrollObserver {
        override fun attach(source: GlassScrollSource): () -> Unit {
            val detach = sources.attach(source)
            val detachParent = parent?.attach(source)
            return {
                detach()
                detachParent?.invoke()
            }
        }
    }

internal val LocalGlassScrollObserver = staticCompositionLocalOf<GlassScrollObserver?> { null }
