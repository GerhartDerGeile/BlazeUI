package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Visibility of the page index overlay for [BlazeTabViewStyle.page]. */
enum class BlazePageIndexDisplayMode {
    /** Show the index when there is more than one page. */
    Automatic,
    /** Show the index for any non-empty page list. */
    Always,
    /** Do not draw an index or reserve space for it. */
    Never,
}

/** An opt-in [BlazeTabView] style created by [BlazeTabViewStyle.page]. */
class BlazePageTabViewStyle internal constructor(val indexDisplayMode: BlazePageIndexDisplayMode)

internal class PageTabIds<T : Any>(val values: List<T>) {
    private val indices = values.withIndex().associate { it.value to it.index }

    init {
        require(indices.size == values.size) { "BlazeTabView page values must be unique" }
    }

    fun indexFor(selection: T): Int? = if (values.isEmpty()) null else indices[selection] ?: 0
}

internal data class PageTabRequest<T : Any>(val ids: PageTabIds<T>, val selection: T, val index: Int)
internal data class RestingTabPage(val index: Int, val key: Any)

internal sealed interface PageTabUpdate<out T> {
    data class Move(val index: Int) : PageTabUpdate<Nothing>
    data class Select<T>(val value: T) : PageTabUpdate<T>
}

internal class PageTabSelectionSync<T : Any> {
    private var request: PageTabRequest<T>? = null
    private var waitingForLayout = false
    private var lastRestingIndex = -1
    private var emittedIndex: Int? = null

    fun update(next: PageTabRequest<T>, resting: RestingTabPage?): PageTabUpdate<T>? {
        val measuredIndex = resting?.let { sample ->
            sample.index.takeIf { next.ids.values.getOrNull(it) == sample.key }
        }
        if (next != request) {
            val acknowledgesGesture = request?.ids === next.ids && emittedIndex == next.index &&
                next.ids.values[next.index] == next.selection
            val mustMove = !acknowledgesGesture && (waitingForLayout || measuredIndex != next.index)
            request = next
            emittedIndex = null
            lastRestingIndex = next.index
            waitingForLayout = mustMove && measuredIndex != next.index
            if (mustMove) return PageTabUpdate.Move(next.index)
        }
        if (measuredIndex == null) return null
        if (waitingForLayout) {
            if (measuredIndex == next.index) waitingForLayout = false
            return null
        }
        if (lastRestingIndex == measuredIndex) return null
        lastRestingIndex = measuredIndex
        val id = next.ids.values[measuredIndex]
        if (id == next.selection) {
            emittedIndex = null
            return null
        }
        emittedIndex = measuredIndex
        return PageTabUpdate.Select(id)
    }
}

private fun PagerState.restingTabPage(): RestingTabPage? {
    if (isScrollInProgress) return null
    val layout = layoutInfo
    if (layout.pageSize == 0) return null
    val index = settledPage
    val page = layout.visiblePagesInfo.firstOrNull { it.index == index && it.offset == 0 } ?: return null
    return RestingTabPage(index, page.key)
}

/**
 * A horizontally swipeable [BlazeTabView], corresponding to SwiftUI `TabView(selection)` with
 * `.tabViewStyle(.page(indexDisplayMode))`. Unlike normal tabs, pages are composed lazily and use no tab bar.
 *
 * Supply an immutable snapshot of [pages] whose values are stable, unique, and saveable by Android (for example,
 * `Int` or `String`). Page identity and `rememberSaveable` state belong to the value, not its index. An empty list
 * displays no page; an absent selection uses the first page without a synthetic [onSelectionChange] call.
 *
 * Set [selection] in [onSelectionChange] to accept a user's newly settled page. Changing [selection] directly moves
 * to that value without firing the callback. A drag which comes back to the same page does not change selection.
 */
@Composable
fun <T : Any> BlazeTabView(
    selection: T,
    onSelectionChange: (T) -> Unit,
    pages: List<T>,
    style: BlazePageTabViewStyle,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val ids = remember(pages) { PageTabIds(pages.toList()) }
    val destination = ids.indexFor(selection)
    if (destination == null) {
        Box(modifier.fillMaxSize())
        return
    }
    val request = rememberUpdatedState(PageTabRequest(ids, selection, destination))
    val callback = rememberUpdatedState(onSelectionChange)
    val pager = remember { PagerState(currentPage = destination) { request.value.ids.values.size } }
    LaunchedEffect(pager) {
        val sync = PageTabSelectionSync<T>()
        snapshotFlow { request.value to pager.restingTabPage() }.collect { (current, resting) ->
            when (val update = sync.update(current, resting)) {
                is PageTabUpdate.Move -> pager.requestScrollToPage(update.index)
                is PageTabUpdate.Select -> callback.value(update.value)
                null -> Unit
            }
        }
    }
    Box(modifier.fillMaxSize()) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            key = { ids.values[it] },
            userScrollEnabled = ids.values.size > 1,
            flingBehavior = PagerDefaults.flingBehavior(pager, pagerSnapDistance = PagerSnapDistance.atMost(1)),
        ) { index -> content(ids.values[index]) }
        if (showsPageIndex(style.indexDisplayMode, ids.values.size)) {
            PageTabIndex(
                pageCount = ids.values.size,
                selectedPage = { pager.settledPage },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp).height(8.dp),
            )
        }
    }
}

internal fun showsPageIndex(mode: BlazePageIndexDisplayMode, pageCount: Int): Boolean = when (mode) {
    BlazePageIndexDisplayMode.Automatic -> pageCount > 1
    BlazePageIndexDisplayMode.Always -> pageCount > 0
    BlazePageIndexDisplayMode.Never -> false
}

@Composable
private fun PageTabIndex(pageCount: Int, selectedPage: () -> Int, modifier: Modifier) {
    val color = if (isBlazeDark()) Color.White else Color.Black
    Canvas(modifier) {
        val diameter = minOf(6.dp.toPx(), size.width, size.height)
        if (diameter <= 0f) return@Canvas
        val step = diameter + 5.dp.toPx()
        val count = minOf(pageCount, 7, ((size.width + step - diameter) / step).toInt().coerceAtLeast(1))
        val selected = selectedPage().coerceIn(0, pageCount - 1)
        val first = (selected - count / 2).coerceIn(0, pageCount - count)
        val start = center.x - (count - 1) * step / 2f
        for (i in 0 until count) {
            val at = if (layoutDirection == LayoutDirection.Rtl) count - 1 - i else i
            val tint = if (first + i == selected) color else color.copy(alpha = 0.28f)
            drawCircle(tint, radius = diameter / 2f, center = Offset(start + at * step, center.y))
        }
    }
}
