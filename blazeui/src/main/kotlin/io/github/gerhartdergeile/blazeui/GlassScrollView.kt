package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.modifier.modifierLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/** Defaults of [BlazeScrollView]. */
object BlazeScrollViewDefaults {
    /** Safe area of the screen: status bar or cutout on top, navigation bar at the bottom, also while hidden. */
    @OptIn(ExperimentalLayoutApi::class)
    val windowInsets: WindowInsets
        @Composable get() = WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top)
            .union(WindowInsets.navigationBarsIgnoringVisibility.only(WindowInsetsSides.Bottom))
}

/** Where a [contentMargins] value applies, like SwiftUI's `ContentMarginPlacement`. */
enum class BlazeContentMarginPlacement {
    /** `.automatic`: the system decides. On a scroll view iOS puts the margin on the scrollable content. */
    Automatic,

    /** `.scrollContent`: the margin insets the scrollable content itself. */
    ScrollContent,

    /** `.scrollIndicators`: the margin insets only the scroll indicators; the content stays put. */
    ScrollIndicators,
}

internal data class ContentMarginsRule(
    val edges: Set<BlazeScrollEdge>,
    val length: Dp?,
    val placement: BlazeContentMarginPlacement,
)

internal data class ResolvedContentMargins(
    val top: Dp = 0.dp,
    val bottom: Dp = 0.dp,
    val leading: Dp = 0.dp,
    val trailing: Dp = 0.dp,
) {
    val isZero: Boolean get() = top == 0.dp && bottom == 0.dp && leading == 0.dp && trailing == 0.dp
}

private class ContentMarginsNode : Modifier.Node()

private data class ContentMarginsElement(val rule: ContentMarginsRule) :
    androidx.compose.ui.node.ModifierNodeElement<ContentMarginsNode>() {
    override fun create() = ContentMarginsNode()
    override fun update(node: ContentMarginsNode) = Unit
}

internal val ModifierLocalContentMargins = modifierLocalOf { emptyList<ContentMarginsRule>() }

/**
 * SwiftUI `.contentMargins(_ edges:_ length:for)`: insets the scrollable content of a [BlazeScrollView] (and a
 * `BlazeList`/`BlazeForm` and a bare `blazeVerticalScroll`/`blazeHorizontalScroll` area — there write it before that
 * modifier, as with `scrollIndicators`) by [length] on [edges], on top of the room the bars already keep clear — as
 * UIKit's `contentInset` sits additively on `adjustedContentInset`.
 *
 * ```
 * BlazeScrollView(Modifier.contentMargins(BlazeScrollEdge.Horizontal, 20.dp)) { … }
 * BlazeList(Modifier.contentMargins(20.dp, BlazeContentMarginPlacement.ScrollContent)) { … }
 * ```
 *
 * Without it nothing changes. Each edge is settled on its own. If every call for an edge asks for
 * [BlazeContentMarginPlacement.ScrollContent], the first one in source order wins, and `0.dp` counts as a value. If one
 * of the calls for an edge uses [BlazeContentMarginPlacement.Automatic], the last call for that edge wins. Negative
 * lengths clamp to 0
 *
 * [BlazeContentMarginPlacement.Automatic] puts the margin on the content, and `.scrollContent` does the same.
 * [BlazeContentMarginPlacement.ScrollIndicators] leaves the content untouched. It is accepted but does not move the
 * indicator yet, which keeps its place 3 pt from the edge.
 */
fun Modifier.contentMargins(
    edges: Set<BlazeScrollEdge> = BlazeScrollEdge.All,
    length: Dp?,
    placement: BlazeContentMarginPlacement = BlazeContentMarginPlacement.Automatic,
): Modifier {
    val rule = ContentMarginsRule(edges, length, placement)
    val rules = contentMarginsRulesOf(this) + rule
    return this.then(ContentMarginsElement(rule))
        .then(Modifier.modifierLocalProvider(ModifierLocalContentMargins) { rules })
}

/** SwiftUI `.contentMargins(_ length:for)`: the same margin on every edge. See [contentMargins] with edges. */
fun Modifier.contentMargins(
    length: Dp,
    placement: BlazeContentMarginPlacement = BlazeContentMarginPlacement.Automatic,
): Modifier = contentMargins(BlazeScrollEdge.All, length, placement)

internal fun contentMarginsRulesOf(modifier: Modifier): List<ContentMarginsRule> =
    modifier.foldIn(emptyList()) { acc, e -> (e as? ContentMarginsElement)?.let { acc + it.rule } ?: acc }

internal fun resolveContentMargins(rules: List<ContentMarginsRule>, forIndicators: Boolean): ResolvedContentMargins {
    fun resolve(edge: BlazeScrollEdge): Dp {
        val applicable = rules.filter { rule ->
            edge in rule.edges && (rule.placement == BlazeContentMarginPlacement.ScrollIndicators) == forIndicators
        }
        val firstExplicit = !forIndicators && applicable.all { it.placement == BlazeContentMarginPlacement.ScrollContent }
        var result = 0.dp
        var hasValue = false
        for (rule in applicable) {
            val length = rule.length
            if (length == null) {
                result = 0.dp
                hasValue = false
            } else if (!firstExplicit || !hasValue) {
                result = length.coerceAtLeast(0.dp)
                hasValue = true
            }
        }
        return result
    }
    return ResolvedContentMargins(
        resolve(BlazeScrollEdge.Top), resolve(BlazeScrollEdge.Bottom),
        resolve(BlazeScrollEdge.Leading), resolve(BlazeScrollEdge.Trailing),
    )
}

internal fun scrollContentMarginsOf(modifier: Modifier): ResolvedContentMargins =
    resolveContentMargins(contentMarginsRulesOf(modifier), forIndicators = false)

internal fun scrollIndicatorMarginsOf(modifier: Modifier): ResolvedContentMargins =
    resolveContentMargins(contentMarginsRulesOf(modifier), forIndicators = true)

/**
 * The SDK wording: `.automatic` limits in compact size classes only; `.never` never limits. `.automatic` behaved the
 * same vertically. Only a 70 pt flick at 1400 pt/s settled one row on, which the near-zero event count of so short a
 * drag also explains without any clamp.
 */
sealed class BlazeScrollTargetBehavior {
    /**
     * SwiftUI `.paging`: the release target snaps to the nearest page of one container size, clamped to one page from
     * the page the drag began on.
     */
    data object Paging : BlazeScrollTargetBehavior()

    /**
     * SwiftUI `.viewAligned`: the release target snaps to the nearest item edge of the [scrollTargetLayout] items, with
     * [anchor] aligning each item like `scrollPosition`'s anchor.
     */
    class ViewAligned(
        val limitBehavior: LimitBehavior = LimitBehavior.Automatic,
        val anchor: BlazeUnitPoint? = null,
    ) : BlazeScrollTargetBehavior() {
        /** The SDK cases. */
        enum class LimitBehavior { Automatic, Always, AlwaysByFew, AlwaysByOne, Never }
    }
}

private class ScrollTargetBehaviorNode : Modifier.Node()

private data class ScrollTargetBehaviorElement(val behavior: BlazeScrollTargetBehavior) :
    androidx.compose.ui.node.ModifierNodeElement<ScrollTargetBehaviorNode>() {
    override fun create() = ScrollTargetBehaviorNode()
    override fun update(node: ScrollTargetBehaviorNode) = Unit
}

internal val ModifierLocalScrollTargetBehavior = modifierLocalOf { null as BlazeScrollTargetBehavior? }

/**
 * SwiftUI `.scrollTargetBehavior(_)`: on release the scroll target is retargeted — to the nearest page
 * ([BlazeScrollTargetBehavior.Paging]) or the nearest item edge ([BlazeScrollTargetBehavior.ViewAligned]) of the
 * projected rest offset. The projection uses the deceleration the release already carries; with a behavior set that is
 * Fast. Without the modifier nothing snaps and nothing changes.
 *
 * Works on a [BlazeList]/`BlazeForm`, on the lazy stacks and grids ([BlazeLazyVStack], [BlazeLazyHStack],
 * [BlazeLazyVGrid], [BlazeLazyHGrid]), on a [BlazeScrollView] and on a bare
 * `blazeVerticalScroll`/`blazeHorizontalScroll` written after it. A navigation stack's own detents still take
 * precedence where they retarget (the existing detent glide runs first) The last behavior written on a chain wins, as
 * in SwiftUI (stacked calls do not blend — the model of every host modifier here).
 */
fun Modifier.scrollTargetBehavior(behavior: BlazeScrollTargetBehavior): Modifier =
    this.then(ScrollTargetBehaviorElement(behavior))
        .then(Modifier.modifierLocalProvider(ModifierLocalScrollTargetBehavior) { behavior })

private class ScrollTargetLayoutNode : Modifier.Node()

private data class ScrollTargetLayoutElement(val isEnabled: Boolean) :
    androidx.compose.ui.node.ModifierNodeElement<ScrollTargetLayoutNode>() {
    override fun create() = ScrollTargetLayoutNode()
    override fun update(node: ScrollTargetLayoutNode) = Unit
}

internal val ModifierLocalScrollTargetLayoutEnabled = modifierLocalOf { true }

/**
 * SwiftUI `.scrollTargetLayout(isEnabled)`: marks the layout whose items [BlazeScrollTargetBehavior.ViewAligned] aligns
 * to. In Blaze the hosts are their own target layout — a [BlazeList] aligns to its rows from its layout info, paging
 * aligns to the container raster — so alignment is on by default without the marker (unlike SwiftUI's opt-in). The
 * marker still does real work here: `false` on a host's modifier (or before a bare `blazeVerticalScroll`/
 * `blazeHorizontalScroll`) switches that scroller's snap retargeting off entirely — a set [scrollTargetBehavior] is
 * then ignored and the normal deceleration applies. The last value written wins, as with the behavior itself; it ends
 * at that scroller, one inside its content keeps its own snap.
 */
fun Modifier.scrollTargetLayout(isEnabled: Boolean = true): Modifier =
    this.then(ScrollTargetLayoutElement(isEnabled))
        .then(Modifier.modifierLocalProvider(ModifierLocalScrollTargetLayoutEnabled) { isEnabled })

internal fun scrollTargetBehaviorOf(modifier: Modifier): BlazeScrollTargetBehavior? =
    modifier.foldIn(null as BlazeScrollTargetBehavior?) { acc, e ->
        (e as? ScrollTargetBehaviorElement)?.behavior ?: acc
    }

internal fun scrollTargetLayoutEnabledOf(modifier: Modifier): Boolean =
    modifier.foldIn(true) { acc, e -> (e as? ScrollTargetLayoutElement)?.isEnabled ?: acc }

internal fun resolveScrollTargetBehavior(modifier: Modifier): BlazeScrollTargetBehavior? =
    if (scrollTargetLayoutEnabledOf(modifier)) scrollTargetBehaviorOf(modifier) else null

internal object ScrollTargetMath {
    fun pagingTarget(projectedPt: Double, startPt: Double, containerPt: Double, maxPt: Double): Double? {
        if (containerPt <= 0.0) return null
        val startPage = kotlin.math.floor(startPt / containerPt + 0.5).toLong()
        val projectedPage = kotlin.math.floor(projectedPt / containerPt + 0.5).toLong()
        val page = projectedPage.coerceIn(startPage - 1, startPage + 1).coerceAtLeast(0)
        return (page * containerPt).coerceIn(0.0, maxPt)
    }

    fun anchorFraction(anchor: BlazeUnitPoint?, orientation: Orientation): Float =
        if (anchor == null) 0f else if (orientation == Orientation.Vertical) anchor.y else anchor.x

    fun alignedOffset(startPt: Double, itemPt: Double, areaPt: Double, fraction: Float): Double =
        startPt - fraction * (areaPt - itemPt)

    fun viewAlignedIndex(projectedPt: Double, count: Int, maxPt: Double, offsetAt: (Int) -> Double): Int? {
        if (count <= 0) return null
        val end = maxPt.coerceAtLeast(0.0)
        val projected = projectedPt.coerceIn(0.0, end)
        fun reach(index: Int) = offsetAt(index).coerceIn(0.0, end)
        var low = 0
        var high = count - 1
        while (low < high) {
            val middle = (low + high) / 2
            if (reach(middle) < projected) low = middle + 1 else high = middle
        }
        return if (low > 0 && abs(projected - reach(low - 1)) < abs(reach(low) - projected)) low - 1 else low
    }
}

internal class ScrollTarget(val offsetPt: Double, val remainingPt: (() -> Double)? = null)

internal typealias ScrollTargetProvider =
    (currentPt: Double, projectedPt: Double, velocityPtPerMs: Double, startPt: Double, containerPt: Double) -> ScrollTarget?

internal fun Modifier.shieldFromScrollHost(): Modifier = this
    .then(Modifier.modifierLocalProvider(ModifierLocalContentMargins) { emptyList<ContentMarginsRule>() })
    .then(Modifier.modifierLocalProvider(ModifierLocalScrollTargetBehavior) { null })
    .then(Modifier.modifierLocalProvider(ModifierLocalScrollTargetLayoutEnabled) { true })

internal fun scrollTargetProviderForScrollState(
    behavior: BlazeScrollTargetBehavior,
    state: ScrollState,
    density: Float,
): ScrollTargetProvider = { _, projected, _, start, container ->
    val maxPt = if (state.maxValue in 1..<Int.MAX_VALUE) (state.maxValue / density).toDouble() else Double.POSITIVE_INFINITY
    when (behavior) {
        BlazeScrollTargetBehavior.Paging -> ScrollTargetMath.pagingTarget(projected, start, container, maxPt)?.let { ScrollTarget(it) }
        is BlazeScrollTargetBehavior.ViewAligned -> null
    }
}

internal fun scrollTargetProviderForLazy(
    behavior: BlazeScrollTargetBehavior,
    source: LazyScrollSource,
    density: Float,
): ScrollTargetProvider = { current, projected, _, start, container ->
    fun pt(px: Float) = (px / density).toDouble()
    fun maxPt() = pt(source.maxOffsetPx).coerceAtLeast(0.0)
    val fraction = if (behavior is BlazeScrollTargetBehavior.ViewAligned) {
        ScrollTargetMath.anchorFraction(behavior.anchor, source.orientation)
    } else 0f
    fun aligned(line: Int) = ScrollTargetMath.alignedOffset(
        pt(source.startOf(line)), pt(source.sizeOf(line)), pt(source.contentAreaPx()), fraction)
    val place: (() -> Double)? = when (behavior) {
        BlazeScrollTargetBehavior.Paging ->
            ScrollTargetMath.pagingTarget(projected, start, container, Double.POSITIVE_INFINITY)?.let { page -> { page } }
        is BlazeScrollTargetBehavior.ViewAligned ->
            ScrollTargetMath.viewAlignedIndex(projected, source.layout().lineCount, maxPt()) { aligned(it) }
                ?.let { line -> { aligned(line) } }
    }
    place?.let {
        val remaining = { it().coerceIn(0.0, maxPt()) - pt(source.offsetPx) }
        ScrollTarget(current + remaining(), remaining)
    }
}

/**
 * A vertically scrolling column with bars over its edges, like SwiftUI's `ScrollView { …
 * }.scrollEdgeEffectStyle(_:for).safeAreaBar(edge: .top) { … }.safeAreaBar(edge: .bottom) { … }`.
 *
 * [topBar] / [bottomBar] / [leadingBar] / [trailingBar] sit inside the safe area ([windowInsets]) over the content; the
 * content starts and ends clear of them, and the scroll edge effect covers the band from the screen's edge to the bar's
 * inner edge. Their sizes come from the bars themselves. [scrollEdgeEffectStyle] / [scrollEdgeEffectEdges] /
 * [scrollEdgeEffectHidden] work as in [Modifier.scrollEdgeEffectStyle] and [Modifier.scrollEdgeEffectHidden]; each edge
 * shows while content lies beyond it ([state] / [horizontalState]). Lateral edges (`Leading`, `Trailing`) stay inactive
 * unless [leadingBar], [trailingBar], or [horizontalState] is provided.
 *
 * [Modifier.refreshable] works here as on a list: pulling the content down past its top shows the iOS refresh spinner,
 * and letting go beyond the trigger height runs the suspend action while the content stays snapped in by the control's
 * height. A short content rubber-bands like any overscroll (`alwaysBounce`); the trigger is the same shown distance.
 *
 * [Modifier.defaultScrollAnchor] can set the initial position, the position when the content or viewport
 * changes size, and the alignment of content smaller than the visible area. Without it, scrolling is unchanged.
 *
 * [Modifier.contentMargins] on [modifier] insets the content inside the scroll range, additively to the bars' room
 * above.
 *
 * [Modifier.scrollTargetBehavior] on [modifier] snaps the release target: `.paging` to the nearest container-sized page
 * (one page at most from the drag's start), `.viewAligned` to the nearest item edge where the host has an item register
 * (the plain column does not yet — see there). With a behavior set the deceleration is Fast.
 *
 * What lies behind the view needs no mention: as UIKit, the scroll edge replays it blurred under the content. The
 * enclosing [BlazeUI] host records it (everything drawn inside the host before and under this view, without glass), and
 * the bars' glass sees it together with the content. [background]: a background of the view's own instead, like SwiftUI's
 * `.background { … }` on the scroll view. A view inside a graphics layer of the app's own (`Modifier.graphicsLayer`,
 * `AnimatedVisibility`) whose layer redraws also shows its own content in that replay.
 */
@Composable
fun BlazeScrollView(
    modifier: Modifier = Modifier,
    state: ScrollState = rememberScrollState(),
    scrollEdgeEffectStyle: BlazeScrollEdgeEffectStyle = BlazeScrollEdgeEffectStyle.Automatic,
    scrollEdgeEffectEdges: Set<BlazeScrollEdge> = BlazeScrollEdge.All,
    windowInsets: WindowInsets = BlazeScrollViewDefaults.windowInsets,
    bounces: Boolean = true,
    alwaysBounce: Boolean = true,
    decelerationRate: BlazeScrollDecelerationRate = BlazeScrollDecelerationRate.Normal,
    background: (@Composable () -> Unit)? = null,
    topBar: (@Composable () -> Unit)? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    leadingBar: (@Composable () -> Unit)? = null,
    trailingBar: (@Composable () -> Unit)? = null,
    scrollEdgeEffectHidden: Boolean = false,
    scrollEdgeEffectHiddenEdges: Set<BlazeScrollEdge> = BlazeScrollEdge.All,
    horizontalState: ScrollState? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val behind = rememberGlassBackdrop()
    val page = rememberGlassBackdrop()
    val ownPage = background != null
    val host = LocalGlassBackdrop.current
    val glass = if (ownPage) page else host
    val hostBehind = if (ownPage) null else host?.behind
    val observer = LocalGlassScrollObserver.current
    val softTop = scrollEdgeEffectStyle == BlazeScrollEdgeEffectStyle.Soft && BlazeScrollEdge.Top in scrollEdgeEffectEdges
    DisposableEffect(observer, state, softTop) {
        val detach = observer?.attach(ScrollStateSource(state, topEdge = if (softTop) GlassTopEdge.Soft else GlassTopEdge.Bar))
        onDispose { detach?.invoke() }
    }
    val contentMargins = scrollContentMarginsOf(modifier)
    val anchors = defaultScrollAnchorsOf(modifier)
    val verticalAnchor = rememberScrollAnchorAxis(state, Orientation.Vertical, anchors)
    val horizontalAnchor = rememberScrollAnchorAxis(horizontalState, Orientation.Horizontal, anchors)
    val scrollBehavior = resolveScrollTargetBehavior(modifier)
    val effectiveDeceleration = if (scrollBehavior != null) BlazeScrollDecelerationRate.Fast else decelerationRate
    val refreshAction = refreshableActionOf(modifier)
    val refreshOverscroll = if (refreshAction != null) rememberBlazeOverscrollEffect(
        scrollState = state, orientation = Orientation.Vertical, bounces = bounces,
        alwaysBounceVertical = alwaysBounce, decelerationRate = effectiveDeceleration) else null
    val refreshFling = if (refreshAction != null) rememberBlazeFlingBehavior(refreshOverscroll, effectiveDeceleration) else null
    val refreshHold = remember { Animatable(0f) }
    var refreshHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current.density
    refreshOverscroll?.scrollTargetProvider =
        scrollBehavior?.let { scrollTargetProviderForScrollState(it, state, density) }
    val dark = isBlazeDark()
    val shownPt = if (refreshOverscroll != null) refreshOverscroll.overscrollYPt else 0f
    val viewportPt = if (refreshHeightPx > 0) refreshHeightPx / density else 0f
    val refreshing = refreshOnRelease(refreshAction, refreshHold, state.interactionSource,
        refreshOverscroll, scrolledAway = { state.value > 0 },
        compensate = { removedPt -> state.scroll { scrollBy(removedPt * density) } })
    if (hostBehind != null && host != null) DisposableEffect(host) {
        host.behindUsers.intValue++
        onDispose { host.behindUsers.intValue-- }
    }
    val stackBars = LocalGlassContentPadding.current
    val tabBarDp = LocalTabBarBottomClearance.current
    val bottomBarHeight = remember { intArrayOf(0) }
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    val inSheet = LocalGlassSheetViewport.current != null
    val keyboardDismiss = Modifier.interactiveKeyboardDismiss(scrollDismissesKeyboardOf(modifier)) { bottomBarHeight[0] }
    SubcomposeLayout(Modifier.fillSheetViewport().then(modifier).shieldFromScrollHost().fillMaxSize()) { constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        fun bar(slot: String, bar: (@Composable () -> Unit)?) = bar?.let {
            subcompose(slot) { CompositionLocalProvider(LocalGlassBackdrop provides glass) { it() } }.map { m -> m.measure(loose) }
        }.orEmpty()
        val top = bar("top", topBar)
        val bottom = bar("bottom", bottomBar)
        bottomBarHeight[0] = bottom.maxOfOrNull { it.height } ?: 0
        val leading = bar("leading", leadingBar)
        val trailing = bar("trailing", trailingBar)

        val isRtl = layoutDirection == LayoutDirection.Rtl
        val topInset = stackBars?.calculateTopPadding()?.roundToPx() ?: windowInsets.getTop(this)
        val keyboardPx = if (stackBars != null && !inSheet) imeBottom else 0
        val bottomInset = maxOf((windowInsets.getBottom(this) - keyboardPx).coerceAtLeast(0),
            ((stackBars?.calculateBottomPadding() ?: 0.dp) + tabBarDp.dp).roundToPx())
        val leftInset = windowInsets.getLeft(this, layoutDirection)
        val rightInset = windowInsets.getRight(this, layoutDirection)
        val leadingInset = if (isRtl) rightInset else leftInset
        val trailingInset = if (isRtl) leftInset else rightInset

        val topBandPx = safeAreaBand(topInset, top.maxOfOrNull { it.height } ?: 0)
        val topBand = topBandPx.toDp()
        val bottomBand = safeAreaBand(bottomInset, bottom.maxOfOrNull { it.height } ?: 0).toDp()
        val leadingBand = if (leadingBar != null) safeAreaBand(leadingInset, leading.maxOfOrNull { it.width } ?: 0).toDp() else 0.dp
        val trailingBand = if (trailingBar != null) safeAreaBand(trailingInset, trailing.maxOfOrNull { it.width } ?: 0).toDp() else 0.dp

        val containerEdges = if (stackBars != null && topBar == null) setOf(BlazeScrollEdge.Top) else emptySet()
        val activeEdges = scrollViewActiveEdges(
            requested = scrollEdgeEffectEdges - containerEdges,
            hasLeading = leadingBar != null || horizontalState != null,
            hasTrailing = trailingBar != null || horizontalState != null,
        )
        val hiddenMod = if (scrollEdgeEffectHidden) Modifier.scrollEdgeEffectHidden(true, scrollEdgeEffectHiddenEdges) else Modifier

        val pageContent = subcompose("page") {
            Box(Modifier.fillMaxSize().then(keyboardDismiss).then(if (ownPage) Modifier.glassBackdropSource(page)
                else if (hostBehind != null && host != null) Modifier.leftOutBehind(host) else Modifier)
                .then(if (refreshAction != null) Modifier.onSizeChanged { refreshHeightPx = it.height } else Modifier)) {
                if (background != null) Box(Modifier.fillMaxSize().glassBackdropSource(behind)) { background() }
                val paddingStart = leadingBand + contentMargins.leading
                val paddingTop = topBand + refreshHold.value.dp + contentMargins.top
                val paddingEnd = trailingBand + contentMargins.trailing
                val paddingBottom = bottomBand + contentMargins.bottom
                Column(Modifier.fillMaxSize()
                    .then(hiddenMod)
                    .scrollEdgeEffectStyle(
                        style = scrollEdgeEffectStyle,
                        edges = activeEdges,
                        state = state,
                        topHeight = topBand,
                        bottomHeight = bottomBand,
                        background = if (ownPage) behind else hostBehind,
                        horizontalState = horizontalState,
                        leadingWidth = if (leadingBar != null) leadingBand else null,
                        trailingWidth = if (trailingBar != null) trailingBand else null,
                    )
                    .scrollAnchorViewport(verticalAnchor, anchors)
                    .then(if (refreshOverscroll != null && refreshFling != null)
                        Modifier.glassScrollIndicator(ScrollStateSource(state, refreshOverscroll))
                            .verticalScroll(state, flingBehavior = refreshFling, overscrollEffect = refreshOverscroll)
                        else Modifier.glassVerticalScrollImpl(state, bounces = bounces, alwaysBounce = alwaysBounce,
                            decelerationRate = decelerationRate,
                            contentPadding = PaddingValues(), targetBehavior = scrollBehavior))
                    .let { m -> if (horizontalState != null) {
                        val withAnchor = m.scrollAnchorViewport(horizontalAnchor, anchors)
                        if (scrollBehavior != null) withAnchor.glassHorizontalScrollImpl(horizontalState, bounces = bounces,
                            alwaysBounce = alwaysBounce, decelerationRate = decelerationRate, targetBehavior = scrollBehavior)
                        else withAnchor.horizontalScroll(horizontalState)
                    } else m }
                    .padding(start = paddingStart, top = paddingTop, end = paddingEnd, bottom = paddingBottom)
                    .let { m ->
                        if (anchors.alignment == null) m else m.alignScrollAnchorContent(verticalAnchor,
                            horizontalAnchor, PaddingValues(paddingStart, paddingTop, paddingEnd, paddingBottom),
                            anchors.alignment)
                    }) {
                    CompositionLocalProvider(LocalGlassScrollObserver provides null) { content() }
                }
                if (refreshAction != null) RefreshIndicator(shownPt, viewportPt, refreshHold.value, refreshing, dark)
            }
        }.map { it.measure(constraints) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            pageContent.forEach { it.place(0, 0) }
            top.forEach { it.place(0, topInset) }
            bottom.forEach { it.place(0, constraints.maxHeight - bottomInset - it.height) }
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

internal fun safeAreaBarAlignment(edge: BlazeScrollEdge): Alignment = when (edge) {
    BlazeScrollEdge.Top -> Alignment.TopCenter
    BlazeScrollEdge.Bottom -> Alignment.BottomCenter
    BlazeScrollEdge.Leading -> Alignment.CenterStart
    BlazeScrollEdge.Trailing -> Alignment.CenterEnd
}

/**
 * SwiftUI `.safeAreaBar(edge:alignment:spacing:content)`: attaches a floating bar to the [edge] (`Top`, `Bottom`,
 * `Leading`, or `Trailing`) of this view, drawn in the enclosing [BlazeUI] presentation layer so glass inside [content]
 * refracts the view behind it.
 *
 * Needs a [BlazeUI] host.
 */
fun Modifier.safeAreaBar(
    edge: BlazeScrollEdge,
    spacing: Dp = 0.dp,
    alignment: Alignment = safeAreaBarAlignment(edge),
    content: @Composable () -> Unit,
): Modifier = composed {
    val anchor = rememberBlazeAnchor()
    var anchorPlacement by remember { mutableStateOf<Rect?>(null) }
    val density = LocalDensity.current
    val insets = BlazeScrollViewDefaults.windowInsets
    val stackBars = LocalGlassContentPadding.current
    val tabBarDp = LocalTabBarBottomClearance.current
    HostedPresentation {
        var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
        var hostPlacement by remember { mutableStateOf<Rect?>(null) }
        Box(Modifier.fillMaxSize().onGloballyPositioned {
            own = it
            hostPlacement = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
        }) {
            if (anchorPlacement == null || hostPlacement == null) return@Box
            val bounds = anchor.boundsIn(own) ?: return@Box
            val screenH = own?.size?.height?.toFloat() ?: return@Box
            val widthDp = with(density) { bounds.width.toDp() }
            val heightDp = with(density) { bounds.height.toDp() }
            val safeTopPx = with(density) { stackBars?.calculateTopPadding()?.toPx() ?: insets.getTop(this).toFloat() }
            val safeBottomPx = with(density) { maxOf(insets.getBottom(this).toFloat(),
                ((stackBars?.calculateBottomPadding() ?: 0.dp) + tabBarDp.dp).toPx()) }
            val topSafe = with(density) { (safeTopPx - bounds.top).coerceAtLeast(0f).toDp() }
            val bottomSafe = with(density) { (safeBottomPx - (screenH - bounds.bottom)).coerceAtLeast(0f).toDp() }
            val pad = when (edge) {
                BlazeScrollEdge.Top -> PaddingValues(top = topSafe + spacing)
                BlazeScrollEdge.Bottom -> PaddingValues(bottom = bottomSafe + spacing)
                BlazeScrollEdge.Leading -> PaddingValues(start = spacing)
                BlazeScrollEdge.Trailing -> PaddingValues(end = spacing)
            }
            Box(
                Modifier
                    .align(AbsoluteAlignment.TopLeft)
                    .absoluteOffset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
                    .size(widthDp, heightDp)
                    .padding(pad),
                contentAlignment = alignment,
            ) {
                content()
            }
        }
    }
    onGloballyPositioned {
        anchor.coordinates = it
        anchorPlacement = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
    }
}

/**
 * Standalone container equivalent of SwiftUI's `.safeAreaBar(edge:alignment:spacing:content)`: places [bar] over
 * [content] on [edge] (`Top`, `Bottom`, `Leading`, or `Trailing`) inside [windowInsets], and passes the clearance the
 * bar takes (the inset, the bar's size and [spacing]) as [PaddingValues] to [content], so the content can scroll
 * beneath the bar and still start and end clear of it.
 */
@Composable
fun BlazeSafeAreaBarContainer(
    edge: BlazeScrollEdge,
    bar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    spacing: Dp = 0.dp,
    alignment: Alignment = safeAreaBarAlignment(edge),
    windowInsets: WindowInsets = WindowInsets(0, 0, 0, 0),
    content: @Composable (PaddingValues) -> Unit,
) {
    val backdrop = LocalGlassBackdrop.current
    SubcomposeLayout(modifier) { constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val barPlaceables = subcompose("bar") {
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop) { bar() }
        }.map { it.measure(loose) }
        val barW = barPlaceables.maxOfOrNull { it.width } ?: 0
        val barH = barPlaceables.maxOfOrNull { it.height } ?: 0
        val isRtl = layoutDirection == LayoutDirection.Rtl
        val insetPx = when (edge) {
            BlazeScrollEdge.Top -> windowInsets.getTop(this)
            BlazeScrollEdge.Bottom -> windowInsets.getBottom(this)
            BlazeScrollEdge.Leading -> if (isRtl) windowInsets.getRight(this, layoutDirection) else windowInsets.getLeft(this, layoutDirection)
            BlazeScrollEdge.Trailing -> if (isRtl) windowInsets.getLeft(this, layoutDirection) else windowInsets.getRight(this, layoutDirection)
        }
        val barAxisPx = if (edge == BlazeScrollEdge.Top || edge == BlazeScrollEdge.Bottom) barH else barW
        val spacingPx = spacing.roundToPx()
        val contentPadding = safeAreaBarPadding(edge, insetPx, barAxisPx, spacingPx, density)
        val contentPlaceables = subcompose("content") { content(contentPadding) }.map { it.measure(constraints) }
        val width = (contentPlaceables.maxOfOrNull { it.width } ?: constraints.minWidth).coerceIn(constraints.minWidth, constraints.maxWidth)
        val height = (contentPlaceables.maxOfOrNull { it.height } ?: constraints.minHeight).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            contentPlaceables.forEach { it.place(0, 0) }
            barPlaceables.forEach { p ->
                val pos = safeAreaBarOffset(edge, width, height, p.width, p.height, insetPx, alignment, layoutDirection)
                p.place(pos.x, pos.y)
            }
        }
    }
}

internal fun scrollViewActiveEdges(
    requested: Set<BlazeScrollEdge>,
    hasLeading: Boolean,
    hasTrailing: Boolean,
): Set<BlazeScrollEdge> = requested.filterTo(mutableSetOf()) { edge ->
    when (edge) {
        BlazeScrollEdge.Top, BlazeScrollEdge.Bottom -> true
        BlazeScrollEdge.Leading -> hasLeading
        BlazeScrollEdge.Trailing -> hasTrailing
    }
}

internal fun safeAreaBarPadding(
    edge: BlazeScrollEdge,
    insetPx: Int,
    barSizePx: Int,
    spacingPx: Int,
    density: Float,
): PaddingValues {
    val totalDp = ((safeAreaBand(insetPx, barSizePx) + spacingPx).coerceAtLeast(0) / density).dp
    return when (edge) {
        BlazeScrollEdge.Top -> PaddingValues(top = totalDp)
        BlazeScrollEdge.Bottom -> PaddingValues(bottom = totalDp)
        BlazeScrollEdge.Leading -> PaddingValues(start = totalDp)
        BlazeScrollEdge.Trailing -> PaddingValues(end = totalDp)
    }
}

internal fun safeAreaBarOffset(
    edge: BlazeScrollEdge,
    containerW: Int,
    containerH: Int,
    barW: Int,
    barH: Int,
    insetPx: Int,
    alignment: Alignment,
    layoutDirection: LayoutDirection,
): IntOffset {
    val aligned = alignment.align(IntSize(barW, barH), IntSize(containerW, containerH), layoutDirection)
    val isRtl = layoutDirection == LayoutDirection.Rtl
    return when (edge) {
        BlazeScrollEdge.Top -> IntOffset(aligned.x, insetPx)
        BlazeScrollEdge.Bottom -> IntOffset(aligned.x, (containerH - insetPx - barH).coerceAtLeast(0))
        BlazeScrollEdge.Leading -> IntOffset(
            if (isRtl) (containerW - insetPx - barW).coerceAtLeast(0) else insetPx,
            aligned.y,
        )
        BlazeScrollEdge.Trailing -> IntOffset(
            if (isRtl) insetPx else (containerW - insetPx - barW).coerceAtLeast(0),
            aligned.y,
        )
    }
}

internal fun safeAreaBand(inset: Int, bar: Int): Int = inset + bar

internal fun scrollRefreshShouldTrigger(shownPt: Float, triggerPt: Float, jobActive: Boolean): Boolean =
    !jobActive && shownPt >= triggerPt

internal fun scrollRefreshVisible(shownPt: Float, holdPt: Float): Boolean =
    shownPt > RefreshControlMath.HIDE_HEIGHT_PT || holdPt > 0f

internal fun scrollRefreshFraction(shownPt: Float, viewportHeightPt: Float, refreshing: Boolean): Float =
    if (refreshing) 1f
    else if (viewportHeightPt <= 0f) 0f
    else (shownPt / RefreshControlMath.snappingHeight(viewportHeightPt)).coerceIn(0f, 1f)
