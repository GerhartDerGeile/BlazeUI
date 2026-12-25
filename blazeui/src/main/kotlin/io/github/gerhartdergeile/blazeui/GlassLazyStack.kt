package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

internal object LazyStackMath {
    val DEFAULT_SPACING: Dp = 8.dp

    fun resolveSpacing(spacing: Dp?): Dp =
        (spacing ?: DEFAULT_SPACING).coerceAtLeast(0.dp)
}

internal class GlassLazyItemSpec(
    val key: Any?,
    val modifier: Modifier,
    val contentType: Any?,
    val content: @Composable () -> Unit,
)

/**
 * Only the items on screen are composed, as SwiftUI creates lazy items "only as needed"; how far past the viewport
 * SwiftUI prefetches is not in the SDK or documentation and is not reproduced here (Compose's own beyond-viewport
 * behaviour stands in).
 */
class BlazeLazyStackScope internal constructor() {
    internal val items = mutableListOf<GlassLazyItemSpec>()

    /**
     * One item with [content]. [key] identifies the item across changes, like `ForEach`'s id;
     * [modifier] is applied to the item itself. [contentType] only guides Compose's reuse of
     * compositions (SwiftUI has no counterpart).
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

/**
 * Only the items on screen are composed, so a stack of thousands of rows starts and scrolls like a short one, as with
 * [BlazeList].
 *
 * ```
 * BlazeLazyVStack(alignment = Alignment.Start, spacing = 8.dp) {
 *     notes.forEach { note ->
 *         item(key = note.id) {
 *             NoteRow(note)
 *         }
 *     }
 * }
 * ```
 *
 * [alignment] is the horizontal alignment every item shares; [spacing] `null` takes the stack's default distance (see
 * [LazyStackMath]).
 *
 * So give the stack a bounded height (a page, a `weight` or a fixed height); a stack inside a vertically scrolling
 * column has no height to scroll in. As on [BlazeList] the host keeps the bars' room (`LocalGlassContentPadding` plus
 * the tab bar's clearance) inside itself: placed below other page content, its items therefore stand deeper than the
 * same stack inside a SwiftUI `ScrollView`.
 *
 * [Modifier.defaultScrollAnchor] sets the initial scroll position (starting directly at the end
 * without composing preceding items when anchored to the bottom), preserves an anchored edge across
 * viewport, bar, and content size changes without moving a user reading earlier items, and aligns
 * short content within the visible area.
 *
 * [topBar] / [bottomBar] / [leadingBar] / [trailingBar] place floating bars over the stack inside the safe area and
 * clear the lazy content around them automatically. Inside a [BlazeNavigationStack] or standalone in [BlazeUI], a
 * [bottomBar] sits directly above the keyboard while it is open, and counts as its accessory for
 * [Modifier.scrollDismissesKeyboard].
 *
 * The modifiers that act on the scroll position are wired through the same helpers as on the other hosts —
 * [Modifier.contentMargins], [Modifier.scrollTargetBehavior] (the host is its own target layout),
 * [Modifier.refreshable], [Modifier.scrollPosition], [Modifier.defaultScrollAnchor],
 * [Modifier.scrollDismissesKeyboard], and [BlazeScrollViewReader] (which finds an item by its `key`). Needs a [BlazeUI]
 * host.
 */
@Composable
fun BlazeLazyVStack(
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    spacing: Dp? = null,
    topBar: (@Composable () -> Unit)? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    leadingBar: (@Composable () -> Unit)? = null,
    trailingBar: (@Composable () -> Unit)? = null,
    content: BlazeLazyStackScope.() -> Unit,
) {
    val items = BlazeLazyStackScope().apply(content).items
    val anchors = defaultScrollAnchorsOf(modifier)
    val state = rememberLazyListState(
        initialFirstVisibleItemIndex = initialLazyAnchorIndex(items.size, anchors.initialOffset, Orientation.Vertical),
    )
    val overscroll = rememberBlazeOverscrollEffect(state)
    val scrollBehavior = resolveScrollTargetBehavior(modifier)
    val fling = rememberBlazeFlingBehavior(overscroll,
        if (scrollBehavior != null) BlazeScrollDecelerationRate.Fast else BlazeScrollDecelerationRate.Normal)
    val source = checkNotNull(overscroll.lazySource)
    val density = LocalDensity.current.density
    overscroll.scrollTargetProvider = scrollBehavior?.let { scrollTargetProviderForLazy(it, source, density) }
    rememberLazyScrollAnchor(state, source, Orientation.Vertical, anchors)
    val refreshAction = refreshableActionOf(modifier)
    val refreshHold = remember { Animatable(0f) }
    var heightPx by remember { mutableIntStateOf(0) }
    val shownPt = if (refreshAction != null) overscroll.overscrollYPt else 0f
    val viewportPt = if (heightPx > 0) heightPx / density else 0f
    val refreshing = refreshOnRelease(refreshAction, refreshHold, state.interactionSource,
        overscroll, scrolledAway = { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0 },
        compensate = { removedPt -> state.scroll { scrollBy(removedPt * density) } })
    val resolvedSpacing = LazyStackMath.resolveSpacing(spacing)
    val verticalArrangement = anchors.alignment?.let { align ->
        val fraction = align.fraction(Orientation.Vertical)
        Arrangement.spacedBy(resolvedSpacing, Alignment.Vertical { size, space ->
            scrollAnchorAlignmentOffset(size, space, fraction)
        })
    } ?: Arrangement.spacedBy(resolvedSpacing)
    val bars = LocalGlassContentPadding.current
    val tabBarClearance = LocalTabBarBottomClearance.current
    val direction = LocalLayoutDirection.current
    val margins = scrollContentMarginsOf(modifier)
    val bottomBarHeight = remember { intArrayOf(0) }
    val keyboardDismiss = Modifier.interactiveKeyboardDismiss(scrollDismissesKeyboardOf(modifier)) { bottomBarHeight[0] }
    val hasBars = topBar != null || bottomBar != null || leadingBar != null || trailingBar != null
    val listBody: @Composable (PaddingValues) -> Unit = { padding ->
        LazyItemsScrollTargets(modifier, source, items, tracks = 1, margins.top)
        Box(Modifier.fillMaxSize().then(keyboardDismiss)) {
            LazyColumn(
                Modifier.fillMaxSize()
                    .onSizeChanged { heightPx = it.height }
                    .glassScrollIndicator(source),
                state = state,
                contentPadding = padding,
                verticalArrangement = verticalArrangement,
                horizontalAlignment = alignment,
                flingBehavior = fling,
                overscrollEffect = overscroll,
            ) {
                items(
                    count = items.size,
                    key = { index -> lazyKey(items[index].key ?: "lazy-item-$index") },
                    contentType = { index -> items[index].contentType },
                ) { index ->
                    val spec = items[index]
                    CompositionLocalProvider(LocalGlassScrollObserver provides null) {
                        Box(spec.modifier) { spec.content() }
                    }
                }
            }
            if (refreshAction != null) RefreshIndicator(shownPt, viewportPt, refreshHold.value, refreshing, isBlazeDark())
        }
    }
    if (!hasBars) {
        bottomBarHeight[0] = 0
        val lazyPadding = PaddingValues(
            start = (bars?.calculateStartPadding(direction) ?: 0.dp) + margins.leading,
            top = (bars?.calculateTopPadding() ?: 0.dp) + margins.top + refreshHold.value.dp,
            end = (bars?.calculateEndPadding(direction) ?: 0.dp) + margins.trailing,
            bottom = (bars?.calculateBottomPadding() ?: 0.dp) + tabBarClearance.dp + margins.bottom,
        )
        Box(Modifier.fillSheetViewport().then(modifier).shieldFromScrollHost().fillMaxSize()) {
            listBody(lazyPadding)
        }
        return
    }
    val glass = LocalGlassBackdrop.current
    val windowInsets = BlazeScrollViewDefaults.windowInsets
    val imeInsets = WindowInsets.ime
    val inSheet = LocalGlassSheetViewport.current != null
    val parentIndicatorBars = rememberUpdatedState(LocalScrollIndicatorBars.current)
    val ownIndicatorTopDp = remember { mutableFloatStateOf(0f) }
    val ownIndicatorBottomDp = remember { mutableFloatStateOf(0f) }
    val indicatorBars = remember {
        ScrollIndicatorBars(
            top = { maxOf(parentIndicatorBars.value?.top?.invoke() ?: 0f, ownIndicatorTopDp.floatValue) },
            bottom = { maxOf(parentIndicatorBars.value?.bottom?.invoke() ?: 0f, ownIndicatorBottomDp.floatValue) },
        )
    }
    SubcomposeLayout(Modifier.fillSheetViewport().then(modifier).shieldFromScrollHost().fillMaxSize()) { constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        fun bar(slot: String, bar: (@Composable () -> Unit)?) = bar?.let {
            subcompose(slot) { CompositionLocalProvider(LocalGlassBackdrop provides glass) { it() } }.map { m -> m.measure(loose) }
        }.orEmpty()
        val top = bar("top", topBar)
        val bottom = bar("bottom", bottomBar)
        val topH = top.maxOfOrNull { it.height } ?: 0
        val bottomH = bottom.maxOfOrNull { it.height } ?: 0
        bottomBarHeight[0] = bottomH
        val leading = bar("leading", leadingBar)
        val trailing = bar("trailing", trailingBar)
        val leadingW = leading.maxOfOrNull { it.width } ?: 0
        val trailingW = trailing.maxOfOrNull { it.width } ?: 0

        val isRtl = layoutDirection == LayoutDirection.Rtl
        val topInset = bars?.calculateTopPadding()?.roundToPx() ?: windowInsets.getTop(this)
        val bottomInset = lazyBarBottomInsetPx(
            windowBottomPx = windowInsets.getBottom(this),
            imeBottomPx = imeInsets.getBottom(this),
            stackBottomPx = bars?.calculateBottomPadding()?.roundToPx() ?: 0,
            tabBarBottomPx = tabBarClearance.dp.roundToPx(),
            inNavigationStack = bars != null,
            inSheet = inSheet,
        )
        val stackStartPx = bars?.calculateStartPadding(layoutDirection)?.roundToPx() ?: 0
        val stackEndPx = bars?.calculateEndPadding(layoutDirection)?.roundToPx() ?: 0
        val windowLeadingPx = if (isRtl) windowInsets.getRight(this, layoutDirection) else windowInsets.getLeft(this, layoutDirection)
        val windowTrailingPx = if (isRtl) windowInsets.getLeft(this, layoutDirection) else windowInsets.getRight(this, layoutDirection)
        val leadingInset = maxOf(stackStartPx, windowLeadingPx)
        val trailingInset = maxOf(stackEndPx, windowTrailingPx)

        val topBand = safeAreaBand(topInset, topH).toDp()
        val bottomBand = safeAreaBand(bottomInset, bottomH).toDp()
        val leadingBand = (if (leadingBar != null) safeAreaBand(leadingInset, leadingW) else leadingInset).toDp()
        val trailingBand = (if (trailingBar != null) safeAreaBand(trailingInset, trailingW) else trailingInset).toDp()
        val lazyPadding = PaddingValues(
            start = leadingBand + margins.leading,
            top = topBand + margins.top + refreshHold.value.dp,
            end = trailingBand + margins.trailing,
            bottom = bottomBand + margins.bottom,
        )
        ownIndicatorTopDp.floatValue = if (topBar != null) topBand.value else 0f
        ownIndicatorBottomDp.floatValue = lazyIndicatorBottomBarDp(bottomBar != null, bottomBand.value, tabBarClearance)
        val listContent = subcompose("list") {
            CompositionLocalProvider(LocalScrollIndicatorBars provides indicatorBars) {
                listBody(lazyPadding)
            }
        }.map { it.measure(constraints) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            listContent.forEach { it.place(0, 0) }
            top.forEach { it.place(0, topInset) }
            bottom.forEach { it.place(0, (constraints.maxHeight - bottomInset - it.height).coerceAtLeast(0)) }
            val safeHeight = (constraints.maxHeight - topInset - bottomInset).coerceAtLeast(0)
            leading.forEach {
                val x = if (isRtl) constraints.maxWidth - leadingInset - it.width else leadingInset
                val y = topInset + ((safeHeight - it.height).coerceAtLeast(0)) / 2
                it.place(x, y)
            }
            trailing.forEach {
                val x = if (isRtl) trailingInset else constraints.maxWidth - trailingInset - it.width
                val y = topInset + ((safeHeight - it.height).coerceAtLeast(0)) / 2
                it.place(x, y)
            }
        }
    }
}

/**
 * Four-argument compatibility overload of [BlazeLazyVStack] without floating bars so positional
 * calls `BlazeLazyVStack(modifier, alignment, spacing, content)` keep compiling alongside the
 * bar-enabled overload.
 */
@Composable
fun BlazeLazyVStack(
    modifier: Modifier,
    alignment: Alignment.Horizontal,
    spacing: Dp?,
    content: BlazeLazyStackScope.() -> Unit,
) {
    BlazeLazyVStack(
        modifier = modifier,
        alignment = alignment,
        spacing = spacing,
        topBar = null,
        bottomBar = null,
        leadingBar = null,
        trailingBar = null,
        content = content,
    )
}

@Deprecated(
    message = "Use the overload with optional bar parameters.",
    level = DeprecationLevel.HIDDEN,
)
@Composable
fun BlazeLazyVStack(
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    spacing: Dp? = null,
    content: BlazeLazyStackScope.() -> Unit,
) {
    BlazeLazyVStack(
        modifier = modifier,
        alignment = alignment,
        spacing = spacing,
        topBar = null,
        bottomBar = null,
        leadingBar = null,
        trailingBar = null,
        content = content,
    )
}

internal fun lazyBarBottomInsetPx(
    windowBottomPx: Int,
    imeBottomPx: Int,
    stackBottomPx: Int,
    tabBarBottomPx: Int,
    inNavigationStack: Boolean,
    inSheet: Boolean,
): Int {
    val stackAndTab = (stackBottomPx + tabBarBottomPx).coerceAtLeast(0)
    if (inNavigationStack) {
        val keyboardPx = if (!inSheet) imeBottomPx else 0
        return maxOf((windowBottomPx - keyboardPx).coerceAtLeast(0), stackAndTab)
    }
    val keyboardPx = if (!inSheet) imeBottomPx else 0
    return maxOf(windowBottomPx.coerceAtLeast(0), keyboardPx.coerceAtLeast(0), stackAndTab)
}

internal fun lazyIndicatorBottomBarDp(
    hasBottomBar: Boolean,
    bottomBandDp: Float,
    tabBarClearanceDp: Float,
): Float {
    if (!hasBottomBar) return 0f
    val tabBarTop = if (tabBarClearanceDp > 0f) (tabBarClearanceDp - TAB_BAR_CONTENT_GAP).coerceAtLeast(0f) else 0f
    return (bottomBandDp - tabBarTop).coerceAtLeast(0f)
}

/**
 * As a shelf it usually stands inside a vertical page (the walls' albums and shelves): a horizontal lazy row takes its
 * height from its items there, so unlike the vertical host it needs no bounded height of its own; given one (a page of
 * its own, a fixed height), it fills it and scrolls horizontally inside it.
 *
 * [alignment] is the vertical alignment every item shares; [spacing] `null` takes the stack's default distance (see
 * [LazyStackMath]). [Modifier.contentMargins], [Modifier.scrollTargetBehavior], [Modifier.scrollPosition] and
 * [BlazeScrollViewReader] are wired as on [BlazeLazyVStack], with the anchor's horizontal part (there: not yet verified
 * on a device at this host); [Modifier.refreshable] does not apply (it pulls vertically). Needs a [BlazeUI] host.
 */
@Composable
fun BlazeLazyHStack(
    modifier: Modifier = Modifier,
    alignment: Alignment.Vertical = Alignment.CenterVertically,
    spacing: Dp? = null,
    content: BlazeLazyStackScope.() -> Unit,
) {
    val items = BlazeLazyStackScope().apply(content).items
    val state = rememberLazyListState()
    val overscroll = rememberBlazeOverscrollEffect(
        scrollState = state, orientation = Orientation.Horizontal)
    val scrollBehavior = resolveScrollTargetBehavior(modifier)
    val fling = rememberBlazeFlingBehavior(overscroll,
        if (scrollBehavior != null) BlazeScrollDecelerationRate.Fast else BlazeScrollDecelerationRate.Normal)
    val density = LocalDensity.current.density
    val source = checkNotNull(overscroll.lazySource)
    overscroll.scrollTargetProvider = scrollBehavior?.let { scrollTargetProviderForLazy(it, source, density) }
    val margins = scrollContentMarginsOf(modifier)
    val lazyPadding = PaddingValues(
        start = margins.leading, top = margins.top,
        end = margins.trailing, bottom = margins.bottom,
    )
    LazyItemsScrollTargets(modifier, source, items, tracks = 1, 0.dp)
    LazyRow(
        Modifier.then(modifier).shieldFromScrollHost(),
        state = state,
        contentPadding = lazyPadding,
        horizontalArrangement = Arrangement.spacedBy(LazyStackMath.resolveSpacing(spacing)),
        verticalAlignment = alignment,
        flingBehavior = fling,
        overscrollEffect = overscroll,
    ) {
        items(
            count = items.size,
            key = { index -> lazyKey(items[index].key ?: "lazy-item-$index") },
            contentType = { index -> items[index].contentType },
        ) { index ->
            val spec = items[index]
            Box(spec.modifier) { spec.content() }
        }
    }
}
