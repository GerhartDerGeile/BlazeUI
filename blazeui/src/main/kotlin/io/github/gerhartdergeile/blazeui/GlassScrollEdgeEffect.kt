package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.TraversableNode.Companion.TraverseDescendantsAction
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.node.traverseAncestors
import androidx.compose.ui.node.traverseDescendants
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** SwiftUI `ScrollEdgeEffectStyle`. */
enum class BlazeScrollEdgeEffectStyle {
    /** `.automatic`: on a plain `ScrollView` + `safeAreaBar`, UIKit leaves the edge off (`0 x 0`, opacity 0). */
    Automatic,
    /** `.soft`: 120 pt soft gradient blur, no +0.03 tint, no keyline; top fades in on scroll. */
    Soft,
    /** `.hard`: exact bar height, strong blur, +0.03 colour matrix, 1 px keyline; top active even at rest. */
    Hard,
}

/**
 * The edges of [scrollEdgeEffectStyle], [scrollEdgeEffectHidden], and [safeAreaBar],
 * like SwiftUI's `Edge` / `Edge.Set` (`.top`, `.bottom`, `.leading`, `.trailing`, `.vertical`, `.horizontal`, `.all`).
 */
enum class BlazeScrollEdge {
    Top,
    Bottom,
    Leading,
    Trailing;

    companion object {
        val Vertical: Set<BlazeScrollEdge> = setOf(Top, Bottom)
        val Horizontal: Set<BlazeScrollEdge> = setOf(Leading, Trailing)
        val All: Set<BlazeScrollEdge> = setOf(Top, Bottom, Leading, Trailing)
    }
}

/**
 * Edges whose scroll edge effect is hidden in this subtree, corresponding to SwiftUI's
 * `.scrollEdgeEffectHidden(_:for)`. Defaults to `emptySet` (no edges hidden).
 */
val LocalBlazeScrollEdgeEffectHiddenEdges: ProvidableCompositionLocal<Set<BlazeScrollEdge>> =
    compositionLocalOf { emptySet() }

/**
 * SwiftUI `.scrollEdgeEffectHidden(_ hidden: Bool = true, for edges: Edge.Set = .all)`.
 *
 * Suppresses (or re-enables when [hidden] is `false`) scroll edge effects on [edges]. Works both when chained
 * directly with [scrollEdgeEffectStyle] (in either order) and when placed on an ancestor such as [BlazeScrollView].
 */
fun Modifier.scrollEdgeEffectHidden(
    hidden: Boolean = true,
    edges: Set<BlazeScrollEdge> = BlazeScrollEdge.All,
): Modifier = this.then(ScrollEdgeHiddenElement(hidden, edges))

internal data class ScrollEdgeHiddenRule(val hidden: Boolean, val edges: Set<BlazeScrollEdge>)

internal fun resolveHiddenScrollEdges(
    baseHidden: Set<BlazeScrollEdge>,
    rules: List<ScrollEdgeHiddenRule>,
): Set<BlazeScrollEdge> {
    if (rules.isEmpty()) return baseHidden
    val result = baseHidden.toMutableSet()
    for (rule in rules) {
        if (rule.hidden) result.addAll(rule.edges) else result.removeAll(rule.edges)
    }
    return result
}

internal fun effectiveScrollEdges(requested: Set<BlazeScrollEdge>, hidden: Set<BlazeScrollEdge>): Set<BlazeScrollEdge> =
    if (hidden.isEmpty()) requested else requested - hidden

@Composable
internal fun rememberEffectiveScrollEdges(
    requested: Set<BlazeScrollEdge>,
    inheritedHidden: Set<BlazeScrollEdge>,
    rules: () -> List<ScrollEdgeHiddenRule>,
): State<Set<BlazeScrollEdge>> {
    val latestRequested = rememberUpdatedState(requested)
    val latestHidden = rememberUpdatedState(inheritedHidden)
    val latestRules = rememberUpdatedState(rules)
    return remember {
        derivedStateOf {
            effectiveScrollEdges(latestRequested.value, resolveHiddenScrollEdges(latestHidden.value, latestRules.value()))
        }
    }
}

internal fun isScrollEdgeVisible(
    edge: BlazeScrollEdge,
    style: BlazeScrollEdgeEffectStyle,
    effectiveEdges: Set<BlazeScrollEdge>,
    scrolledPastEdge: Boolean,
    edgeActive: Boolean = true,
): Boolean {
    if (style == BlazeScrollEdgeEffectStyle.Automatic) return false
    if (edge !in effectiveEdges) return false
    if (!edgeActive) return false
    return style == BlazeScrollEdgeEffectStyle.Hard || scrolledPastEdge
}

private const val SCROLL_EDGE_HIDDEN_TRAVERSE_KEY = "io.github.gerhartdergeile.blazeui.ScrollEdgeHidden"

private class ScrollEdgeHiddenElement(
    val hidden: Boolean,
    val edges: Set<BlazeScrollEdge>,
) : ModifierNodeElement<ScrollEdgeHiddenNode>() {
    override fun create() = ScrollEdgeHiddenNode(hidden, edges)
    override fun update(node: ScrollEdgeHiddenNode) {
        node.hidden = hidden
        node.edges = edges
    }
    override fun equals(other: Any?) =
        other is ScrollEdgeHiddenElement && other.hidden == hidden && other.edges == edges
    override fun hashCode() = 31 * hidden.hashCode() + edges.hashCode()
}

private class ScrollEdgeHiddenNode(
    hidden: Boolean,
    edges: Set<BlazeScrollEdge>,
) : Modifier.Node(), TraversableNode {
    var hidden by mutableStateOf(hidden)
    var edges by mutableStateOf(edges)
    override val traverseKey: Any get() = SCROLL_EDGE_HIDDEN_TRAVERSE_KEY
}

private class ScrollEdgeHiddenReaderElement(
    val onNodeChange: (ScrollEdgeHiddenReaderNode?) -> Unit,
) : ModifierNodeElement<ScrollEdgeHiddenReaderNode>() {
    override fun create() = ScrollEdgeHiddenReaderNode(onNodeChange)
    override fun update(node: ScrollEdgeHiddenReaderNode) {
        node.onNodeChange = onNodeChange
    }
    override fun equals(other: Any?) =
        other is ScrollEdgeHiddenReaderElement && other.onNodeChange === onNodeChange
    override fun hashCode() = onNodeChange.hashCode()
}

private class ScrollEdgeHiddenReaderNode(
    var onNodeChange: (ScrollEdgeHiddenReaderNode?) -> Unit,
) : Modifier.Node() {
    override fun onAttach() { onNodeChange(this) }
    override fun onDetach() { onNodeChange(null) }

    fun collectRules(): List<ScrollEdgeHiddenRule> {
        if (!isAttached) return emptyList()
        val ancestors = mutableListOf<ScrollEdgeHiddenRule>()
        traverseAncestors(SCROLL_EDGE_HIDDEN_TRAVERSE_KEY) { node ->
            if (node is ScrollEdgeHiddenNode) {
                ancestors.add(ScrollEdgeHiddenRule(node.hidden, node.edges))
            }
            true
        }
        ancestors.reverse()
        val ownCoords = runCatching { requireLayoutCoordinates() }.getOrNull()
        val sameNodeAfter = mutableListOf<ScrollEdgeHiddenRule>()
        if (ownCoords != null) {
            traverseDescendants(SCROLL_EDGE_HIDDEN_TRAVERSE_KEY) { node ->
                if (node is ScrollEdgeHiddenNode) {
                    val nodeCoords = runCatching { node.requireLayoutCoordinates() }.getOrNull()
                    if (nodeCoords === ownCoords) {
                        sameNodeAfter.add(ScrollEdgeHiddenRule(node.hidden, node.edges))
                        TraverseDescendantsAction.ContinueTraversal
                    } else {
                        TraverseDescendantsAction.SkipSubtreeAndContinueTraversal
                    }
                } else {
                    TraverseDescendantsAction.ContinueTraversal
                }
            }
        }
        return ancestors + sameNodeAfter
    }
}

/**
 * Scroll edge effect on a scroll container, like SwiftUI's `.scrollEdgeEffectStyle(_:for)`: content that scrolls under
 * the top, bottom, leading or trailing edge is blurred there, so bars on top stay readable. Place it before
 * `verticalScroll` / `horizontalScroll`.
 */
fun Modifier.scrollEdgeEffectStyle(
    style: BlazeScrollEdgeEffectStyle = BlazeScrollEdgeEffectStyle.Automatic,
    edges: Set<BlazeScrollEdge> = BlazeScrollEdge.All,
    state: ScrollState? = null,
    topHeight: Dp? = null,
    bottomHeight: Dp? = null,
    background: GlassBackdrop? = null,
    horizontalState: ScrollState? = null,
    leadingWidth: Dp? = null,
    trailingWidth: Dp? = null,
): Modifier = composed {
    if (style == BlazeScrollEdgeEffectStyle.Automatic) return@composed this
    val soft = style == BlazeScrollEdgeEffectStyle.Soft
    val dark = isBlazeDark()
    val insets = LocalDensity.current
    val layoutDir = LocalLayoutDirection.current
    val isRtl = layoutDir == LayoutDirection.Rtl
    val localHidden = LocalBlazeScrollEdgeEffectHiddenEdges.current
    var readerNode by remember { mutableStateOf<ScrollEdgeHiddenReaderNode?>(null) }
    var placedTick by remember { mutableIntStateOf(0) }
    val onReaderChange = remember { { n: ScrollEdgeHiddenReaderNode? -> readerNode = n } }

    val baseTop = topHeight ?: with(insets) { WindowInsets.statusBars.getTop(this).toDp() } + BLAZE_NAVIGATION_BAR_HEIGHT.dp
    val baseBottom = bottomHeight ?: with(insets) { WindowInsets.navigationBars.getBottom(this).toDp() } + DEFAULT_BOTTOM_BAR
    val lateralInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
    val baseLeading = leadingWidth ?: with(insets) {
        (if (isRtl) lateralInsets.getRight(this, layoutDir) else lateralInsets.getLeft(this, layoutDir)).toDp()
    } + DEFAULT_LATERAL_BAR
    val baseTrailing = trailingWidth ?: with(insets) {
        (if (isRtl) lateralInsets.getLeft(this, layoutDir) else lateralInsets.getRight(this, layoutDir)).toDp()
    } + DEFAULT_LATERAL_BAR

    val top = if (soft) maxOf(baseTop, GlassScrollEdgeSpec.SOFT_BAND_MIN_DP.dp) else baseTop
    val bottom = if (soft) maxOf(baseBottom, GlassScrollEdgeSpec.SOFT_BAND_MIN_DP.dp) else baseBottom
    val leading = if (soft) maxOf(baseLeading, GlassScrollEdgeSpec.SOFT_BAND_MIN_DP.dp) else baseLeading
    val trailing = if (soft) maxOf(baseTrailing, GlassScrollEdgeSpec.SOFT_BAND_MIN_DP.dp) else baseTrailing

    val tracker = remember { ScrollEdgeTracker() }
    tracker.isRtl = isRtl

    val effectiveEdges by rememberEffectiveScrollEdges(edges, localHidden) {
        placedTick
        readerNode?.collectRules().orEmpty()
    }
    val explicitHorizontalOnly = (BlazeScrollEdge.Top !in edges && BlazeScrollEdge.Bottom !in edges) &&
        (BlazeScrollEdge.Leading in edges || BlazeScrollEdge.Trailing in edges)

    val topVisible by remember(state, style) {
        derivedStateOf {
            isScrollEdgeVisible(
                edge = BlazeScrollEdge.Top,
                style = style,
                effectiveEdges = effectiveEdges,
                scrolledPastEdge = if (state == null) !tracker.atTop else state.value > 0,
            )
        }
    }
    val bottomVisible by remember(state, style) {
        derivedStateOf {
            isScrollEdgeVisible(
                edge = BlazeScrollEdge.Bottom,
                style = style,
                effectiveEdges = effectiveEdges,
                scrolledPastEdge = if (state == null) !tracker.atBottom else state.value < state.maxValue,
            )
        }
    }
    val leadingVisible by remember(horizontalState, leadingWidth, explicitHorizontalOnly, style) {
        derivedStateOf {
            val active = horizontalState != null || leadingWidth != null || explicitHorizontalOnly || tracker.hasHorizontalScroll
            val scrolled = when {
                horizontalState != null -> horizontalState.value > 0
                else -> tracker.hasHorizontalScroll && !tracker.atLeading
            }
            isScrollEdgeVisible(BlazeScrollEdge.Leading, style, effectiveEdges, scrolled, edgeActive = active)
        }
    }
    val trailingVisible by remember(horizontalState, trailingWidth, explicitHorizontalOnly, style) {
        derivedStateOf {
            val active = horizontalState != null || trailingWidth != null || explicitHorizontalOnly || tracker.hasHorizontalScroll
            val scrolled = when {
                horizontalState != null -> horizontalState.value < horizontalState.maxValue
                explicitHorizontalOnly || tracker.hasHorizontalScroll -> !tracker.atTrailing
                else -> false
            }
            isScrollEdgeVisible(BlazeScrollEdge.Trailing, style, effectiveEdges, scrolled, edgeActive = active)
        }
    }

    val topEdge = rememberBlazeScrollEdge(topVisible)
    val bottomEdge = rememberBlazeScrollEdge(bottomVisible)
    val leadingEdge = rememberBlazeScrollEdge(leadingVisible)
    val trailingEdge = rememberBlazeScrollEdge(trailingVisible)
    val host = if (background == null) LocalGlassBackdrop.current else null
    val hostBehind = host?.behind
    if (hostBehind != null && host != null) {
        androidx.compose.runtime.DisposableEffect(host) {
            host.behindUsers.intValue++
            onDispose { host.behindUsers.intValue-- }
        }
    }
    val effectiveBackground = background ?: hostBehind
    val content = rememberGraphicsLayer()
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val needsNestedScroll = state == null || horizontalState == null
    (if (needsNestedScroll) nestedScroll(tracker) else this)
        .then(if (hostBehind != null && host != null) Modifier.leftOutBehind(host) else Modifier)
        .then(ScrollEdgeHiddenReaderElement(onReaderChange))
        .onGloballyPositioned {
            val firstPlacement = coordinates == null
            coordinates = it
            if (firstPlacement) placedTick++
        }
        .drawWithContent {
            val pt = topEdge.opacity.value
            val pb = bottomEdge.opacity.value
            val pl = leadingEdge.opacity.value
            val pr = trailingEdge.opacity.value
            if (pt <= 0f && pb <= 0f && pl <= 0f && pr <= 0f) { drawContent(); return@drawWithContent }
            val bg = effectiveBackground
            val offset = run {
                val own = coordinates?.takeIf { it.isAttached }; val at = bg?.coordinates?.takeIf { it.isAttached }
                if (own != null && at != null) at.positionInRoot() - own.positionInRoot() else Offset.Zero
            }
            recordContent(content)
            val raw = topEdge.layers[0]
            raw.record(Density(density, fontScale), layoutDirection, IntSize(size.width.toInt(), size.height.toInt())) {
                if (bg != null) translate(offset.x, offset.y) { drawLayer(bg.layer) }
                drawLayer(content)
            }
            drawLayer(content)
            if (pt > 0f) drawScrollEdge(topEdge, raw, bg?.layer, top, dark, pt, backgroundOffset = offset, soft = soft)
            if (pb > 0f) drawScrollEdge(bottomEdge, raw, bg?.layer, bottom, dark, pb, bottom = true, backgroundOffset = offset, soft = soft)
            if (pl > 0f) drawHorizontalScrollEdge(leadingEdge, raw, bg?.layer, leading, dark, pl, right = isRtl, backgroundOffset = offset, soft = soft)
            if (pr > 0f) drawHorizontalScrollEdge(trailingEdge, raw, bg?.layer, trailing, dark, pr, right = !isRtl, backgroundOffset = offset, soft = soft)
        }
}

internal class ScrollEdgeTracker : NestedScrollConnection {
    private var offset by mutableFloatStateOf(0f)
    val atTop: Boolean get() = offset < 0.5f
    var atBottom by mutableStateOf(false); private set

    private var horizontalOffset by mutableFloatStateOf(0f)
    val atLeading: Boolean get() = horizontalOffset < 0.5f
    var atTrailing by mutableStateOf(false); private set
    var hasHorizontalScroll by mutableStateOf(false); private set
    var isRtl: Boolean = false

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed.y != 0f || available.y != 0f) update(consumed.y, available.y)
        if (consumed.x != 0f || available.x != 0f) updateHorizontal(consumed.x, available.x, isRtl)
        return Offset.Zero
    }

    fun update(consumed: Float, available: Float) {
        offset = if (available > 0f) 0f else (offset - consumed).coerceAtLeast(0f)
        if (consumed > 0f) atBottom = false
        if (available < 0f) atBottom = true
    }

    fun updateHorizontal(consumed: Float, available: Float, rtl: Boolean = false) {
        hasHorizontalScroll = true
        val c = if (rtl) -consumed else consumed
        val a = if (rtl) -available else available
        horizontalOffset = if (a > 0f) 0f else (horizontalOffset - c).coerceAtLeast(0f)
        if (c > 0f) atTrailing = false
        if (a < 0f) atTrailing = true
    }
}

internal val DEFAULT_BOTTOM_BAR = 64.dp

internal val DEFAULT_LATERAL_BAR = 64.dp
