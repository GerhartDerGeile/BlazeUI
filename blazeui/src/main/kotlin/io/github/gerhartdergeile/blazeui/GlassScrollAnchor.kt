package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Constraints
import kotlin.math.abs
import kotlin.math.roundToInt

/** The independent roles of SwiftUI's [defaultScrollAnchor]. */
enum class BlazeScrollAnchorRole {
    /** Where a new scroll view first shows its content. */
    InitialOffset,
    /** Whether to keep the anchored position when the content or viewport changes size. */
    SizeChanges,
    /** Where content shorter than the visible area sits. */
    Alignment,
}

/**
 * Sets the same default [anchor] for each [BlazeScrollAnchorRole] on a [BlazeScrollView] or
 * [BlazeLazyVStack]. The point applies along each enabled scrolling axis; horizontally, 0 is leading.
 *
 * The user remains free to scroll away from that anchor. [anchor] may be null to remove the defaults.
 */
fun Modifier.defaultScrollAnchor(anchor: BlazeUnitPoint?): Modifier =
    this then ScrollAnchorElement(anchor, null)

/**
 * Changes the default [anchor] for just [forRole] on a [BlazeScrollView] or [BlazeLazyVStack]. Later calls win for the
 * roles they set. A null anchor clears only the specified role.
 */
fun Modifier.defaultScrollAnchor(anchor: BlazeUnitPoint?, forRole: BlazeScrollAnchorRole): Modifier =
    this then ScrollAnchorElement(anchor, forRole)

private class ScrollAnchorNode : Modifier.Node()

private data class ScrollAnchorElement(val anchor: BlazeUnitPoint?, val role: BlazeScrollAnchorRole?) :
    ModifierNodeElement<ScrollAnchorNode>() {
    override fun create() = ScrollAnchorNode()
    override fun update(node: ScrollAnchorNode) = Unit
}

internal data class ResolvedScrollAnchors(
    val initialOffset: BlazeUnitPoint? = null,
    val sizeChanges: BlazeUnitPoint? = null,
    val alignment: BlazeUnitPoint? = null,
) {
    val isEmpty: Boolean get() = initialOffset == null && sizeChanges == null && alignment == null
}

private val noScrollAnchors = ResolvedScrollAnchors()

internal fun defaultScrollAnchorsOf(modifier: Modifier): ResolvedScrollAnchors =
    modifier.foldIn(noScrollAnchors) { resolved, element ->
        if (element !is ScrollAnchorElement) resolved else when (element.role) {
            null -> if (element.anchor == null) noScrollAnchors else
                ResolvedScrollAnchors(element.anchor, element.anchor, element.anchor)
            BlazeScrollAnchorRole.InitialOffset -> resolved.copy(initialOffset = element.anchor)
            BlazeScrollAnchorRole.SizeChanges -> resolved.copy(sizeChanges = element.anchor)
            BlazeScrollAnchorRole.Alignment -> resolved.copy(alignment = element.anchor)
        }
    }

internal fun BlazeUnitPoint.fraction(orientation: Orientation): Float {
    val raw = if (orientation == Orientation.Vertical) y else x
    return if (raw.isFinite()) raw.coerceIn(0f, 1f) else 0f
}

private fun anchoredScrollOffset(maxOffset: Int, fraction: Float): Int =
    (maxOffset.toDouble() * fraction).roundToInt()

internal fun scrollAnchorTarget(
    previousMaxOffset: Int?,
    maxOffset: Int,
    previousOffset: Int,
    initial: Float?,
    sizeChanges: Float?,
    interactionInProgress: Boolean,
): Int? {
    if (interactionInProgress) return null
    if (previousMaxOffset == null) {
        return initial?.takeIf { previousOffset == 0 }?.let { anchoredScrollOffset(maxOffset, it) }
    }
    if (sizeChanges == null || previousMaxOffset == maxOffset) return null
    val wasAnchored = abs(previousOffset - anchoredScrollOffset(previousMaxOffset, sizeChanges)) <= 1
    return if (wasAnchored) anchoredScrollOffset(maxOffset, sizeChanges) else null
}

internal fun scrollAnchorAlignmentOffset(content: Int, area: Int, fraction: Float): Int =
    anchoredScrollOffset((area - content).coerceAtLeast(0), fraction)

internal class ScrollAnchorHistory {
    private var previousMax: Int? = null
    private val passiveClamp = mutableStateOf<Int?>(null)

    fun noteActualOffset(offset: Int) {
        if (passiveClamp.value?.let { it != offset } == true) passiveClamp.value = null
    }

    fun movedAfterClamp(readOffset: () -> Int): Boolean =
        passiveClamp.value?.let { readOffset() != it } == true

    fun target(before: Int, max: Int, initial: Float?, sizeChanges: Float?, busy: Boolean): Int? {
        noteActualOffset(before)
        if (sizeChanges == null) passiveClamp.value = null
        val desired = scrollAnchorTarget(previousMax, max, before, initial,
            sizeChanges.takeIf { passiveClamp.value == null }, interactionInProgress = false)
        if (sizeChanges != null && previousMax?.let { it > max } == true && desired != max && before > max) {
            passiveClamp.value = max
        }
        previousMax = max
        return if (busy) null else desired
    }
}

internal class ScrollAnchorAxis(
    val state: ScrollState,
    val orientation: Orientation,
    private val initialVisited: MutableState<Boolean>?,
) {
    var viewport: Int = 0
    val history = ScrollAnchorHistory()

    fun place(before: Int, initial: Float?, sizeChanges: Float?) {
        Snapshot.withoutReadObservation {
            val max = state.maxValue
            if (viewport == 0 || state.viewportSize == 0 || max == Int.MAX_VALUE) return@withoutReadObservation
            val current = state.value
            val interveningMovement = current != before.coerceAtMost(max)
            val target = history.target(if (interveningMovement) current else before, max,
                initial?.takeIf { initialVisited?.value == false }, sizeChanges,
                state.isScrollInProgress || interveningMovement)
            if (initialVisited != null) initialVisited.value = true
            if (target != null && target != current) {
                state.dispatchRawDelta((target - current).toFloat())
            }
        }
    }
}

@Composable
internal fun rememberScrollAnchorAxis(
    state: ScrollState?,
    orientation: Orientation,
    anchors: ResolvedScrollAnchors,
): ScrollAnchorAxis? {
    if (state == null) return null
    val enabled = !anchors.isEmpty
    val allowInitial = remember(state, orientation) { anchors.initialOffset != null }
    val visited = if (allowInitial) rememberSaveable(state, orientation) { mutableStateOf(false) } else null
    if (!enabled) return null
    val axis = remember(state, orientation, visited) { ScrollAnchorAxis(state, orientation, visited) }
    if (anchors.sizeChanges != null) LaunchedEffect(axis) {
        snapshotFlow { axis.history.movedAfterClamp { state.value } }.collect { departed ->
            if (departed) axis.history.noteActualOffset(state.value)
        }
    }
    return axis
}

internal fun Modifier.scrollAnchorViewport(axis: ScrollAnchorAxis?, anchors: ResolvedScrollAnchors): Modifier {
    if (axis == null) return this
    val vertical = axis.orientation == Orientation.Vertical
    val initial = anchors.initialOffset?.fraction(axis.orientation)
    val sizeChanges = anchors.sizeChanges?.fraction(axis.orientation)
    return layout { measurable, constraints ->
        val max = if (vertical) constraints.maxHeight else constraints.maxWidth
        axis.viewport = if (max == Constraints.Infinity) 0 else max
        val before = Snapshot.withoutReadObservation { axis.state.value }
        val placeable = measurable.measure(constraints)
        var pending = true
        layout(placeable.width, placeable.height) {
            if (pending) {
                pending = false
                axis.place(before, initial, sizeChanges)
            }
            placeable.place(0, 0)
        }
    }
}

internal fun Modifier.alignScrollAnchorContent(
    vertical: ScrollAnchorAxis?,
    horizontal: ScrollAnchorAxis?,
    padding: PaddingValues,
    anchor: BlazeUnitPoint?,
): Modifier {
    if (anchor == null || (vertical == null && horizontal == null)) return this
    return layout { measurable, constraints ->
        val inner = constraints.copy(
            minWidth = if (horizontal != null) 0 else constraints.minWidth,
            minHeight = if (vertical != null) 0 else constraints.minHeight,
        )
        val content = measurable.measure(inner)
        val width = horizontal?.let {
            (it.viewport - padding.calculateLeftPadding(layoutDirection).roundToPx() -
                padding.calculateRightPadding(layoutDirection).roundToPx()).coerceAtLeast(0)
        } ?: 0
        val height = vertical?.let {
            (it.viewport - padding.calculateTopPadding().roundToPx() -
                padding.calculateBottomPadding().roundToPx()).coerceAtLeast(0)
        } ?: 0
        val x = scrollAnchorAlignmentOffset(content.width, width, anchor.fraction(Orientation.Horizontal))
        val y = scrollAnchorAlignmentOffset(content.height, height, anchor.fraction(Orientation.Vertical))
        layout(maxOf(content.width, width, constraints.minWidth).coerceAtMost(constraints.maxWidth),
            maxOf(content.height, height, constraints.minHeight).coerceAtMost(constraints.maxHeight)) {
            content.placeRelative(x, y)
        }
    }
}

internal fun initialLazyAnchorIndex(
    itemCount: Int,
    initialOffset: BlazeUnitPoint?,
    orientation: Orientation,
): Int {
    if (itemCount <= 1 || initialOffset == null) return 0
    val fraction = initialOffset.fraction(orientation)
    if (fraction <= 0f) return 0
    if (fraction >= 1f) return itemCount - 1
    return ((itemCount - 1) * fraction).roundToInt().coerceIn(0, itemCount - 1)
}

internal data class LazyAnchorSnapshot(
    val totalItemsCount: Int,
    val viewportPx: Int,
    val beforePaddingPx: Int,
    val afterPaddingPx: Int,
    val firstVisibleIndex: Int,
    val firstVisibleScrollOffset: Int,
    val lastVisibleIndex: Int?,
    val lastVisibleEndPx: Int?,
    val lastVisibleSizePx: Int?,
    val canScrollForward: Boolean,
    val canScrollBackward: Boolean,
    val isScrollInProgress: Boolean,
    val estimatedOffsetPx: Float = 0f,
    val estimatedMaxOffsetPx: Float = 0f,
    val firstVisibleKey: Any? = null,
) {
    val contentAreaPx: Int get() = (viewportPx - beforePaddingPx - afterPaddingPx).coerceAtLeast(0)

    val tailGapPx: Int?
        get() = when {
            totalItemsCount <= 0 -> 0
            lastVisibleIndex == totalItemsCount - 1 && lastVisibleEndPx != null ->
                (lastVisibleEndPx - contentAreaPx).coerceAtLeast(0)
            else -> null
        }

    val isAtBottom: Boolean
        get() = totalItemsCount <= 0 ||
            (!canScrollForward && (tailGapPx == null || tailGapPx!! <= 1)) ||
            (tailGapPx != null && tailGapPx!! <= 1)
}

internal sealed class LazyAnchorAction {
    data object None : LazyAnchorAction()
    data class JumpTo(val index: Int, val scrollOffsetPx: Int = 0) : LazyAnchorAction()
    data class ScrollToOffset(val targetOffsetPx: Float) : LazyAnchorAction()
}

internal class LazyScrollAnchorHistory(
    private val initialVisited: MutableState<Boolean>? = null,
) {
    private var previous: LazyAnchorSnapshot? = null
    private var anchoredAtBottom: Boolean = false
    private var passivelyClampedToBottom: Boolean = false
    private var clampKey: Any? = null
    private var clampIndex: Int = 0
    private var clampOffset: Int = 0
    private var pendingBottomFollow: Boolean = false
    private var intermediateHistory: ScrollAnchorHistory? = null

    fun step(
        snapshot: LazyAnchorSnapshot,
        initialFraction: Float?,
        sizeChangesFraction: Float?,
    ): LazyAnchorAction {
        if (snapshot.viewportPx <= 0 || snapshot.contentAreaPx <= 0) return LazyAnchorAction.None
        val prev = previous

        val canRunInitial = initialFraction != null && (initialVisited?.value == false)
        if (canRunInitial && (prev == null || prev.totalItemsCount == 0)) {
            if (snapshot.totalItemsCount == 0) {
                anchoredAtBottom = sizeChangesFraction != null && sizeChangesFraction >= 1f
                previous = snapshot
                return LazyAnchorAction.None
            }
            initialVisited.value = true
            previous = snapshot
            return when {
                initialFraction >= 1f -> {
                    anchoredAtBottom = true
                    passivelyClampedToBottom = false
                    if (snapshot.isScrollInProgress || snapshot.isAtBottom) LazyAnchorAction.None
                    else bottomJump(snapshot).also { pendingBottomFollow = it !is LazyAnchorAction.None }
                }
                initialFraction <= 0f -> {
                    anchoredAtBottom = false
                    LazyAnchorAction.None
                }
                else -> {
                    anchoredAtBottom = false
                    if (!snapshot.isScrollInProgress && snapshot.firstVisibleIndex == 0 &&
                        snapshot.firstVisibleScrollOffset == 0 && snapshot.canScrollForward) {
                        val targetIndex = ((snapshot.totalItemsCount - 1) * initialFraction)
                            .roundToInt().coerceIn(0, snapshot.totalItemsCount - 1)
                        if (targetIndex > 0) LazyAnchorAction.JumpTo(targetIndex, 0) else LazyAnchorAction.None
                    } else LazyAnchorAction.None
                }
            }
        }

        if (prev == null) {
            anchoredAtBottom = snapshot.isAtBottom
            previous = snapshot
            return LazyAnchorAction.None
        }

        if (sizeChangesFraction == null) {
            passivelyClampedToBottom = false
            intermediateHistory = null
            anchoredAtBottom = snapshot.isAtBottom
            if (pendingBottomFollow) {
                previous = snapshot
                if (snapshot.isScrollInProgress || snapshot.isAtBottom) {
                    pendingBottomFollow = false
                    return LazyAnchorAction.None
                }
                val stillTail = snapshot.lastVisibleIndex == snapshot.totalItemsCount - 1 &&
                    (snapshot.tailGapPx ?: 0) > 1
                if (stillTail) {
                    return bottomJump(snapshot).also { pendingBottomFollow = it !is LazyAnchorAction.None }
                }
                pendingBottomFollow = false
                return LazyAnchorAction.None
            }
            previous = snapshot
            return LazyAnchorAction.None
        }

        if (sizeChangesFraction >= 1f) {
            intermediateHistory = null
            return stepBottom(prev, snapshot)
        }

        passivelyClampedToBottom = false
        pendingBottomFollow = false
        anchoredAtBottom = snapshot.isAtBottom
        previous = snapshot
        if (sizeChangesFraction <= 0f) {
            intermediateHistory = null
            return LazyAnchorAction.None
        }
        val maxOffset = snapshot.estimatedMaxOffsetPx
        if (!maxOffset.isFinite() || maxOffset < 0f) return LazyAnchorAction.None
        val history = intermediateHistory ?: ScrollAnchorHistory().also {
            if (prev.estimatedMaxOffsetPx.isFinite() && prev.estimatedMaxOffsetPx >= 0f) {
                it.target(
                    before = prev.estimatedOffsetPx.roundToInt(),
                    max = prev.estimatedMaxOffsetPx.roundToInt(),
                    initial = null,
                    sizeChanges = sizeChangesFraction,
                    busy = true,
                )
            }
            intermediateHistory = it
        }
        val target = history.target(
            before = prev.estimatedOffsetPx.roundToInt(),
            max = maxOffset.roundToInt(),
            initial = null,
            sizeChanges = sizeChangesFraction,
            busy = snapshot.isScrollInProgress,
        )
        return if (target != null && abs(target - snapshot.estimatedOffsetPx) > 1f) {
            LazyAnchorAction.ScrollToOffset(target.toFloat())
        } else LazyAnchorAction.None
    }

    private fun stepBottom(prev: LazyAnchorSnapshot, snapshot: LazyAnchorSnapshot): LazyAnchorAction {
        if (snapshot.isScrollInProgress) {
            pendingBottomFollow = false
            passivelyClampedToBottom = false
            anchoredAtBottom = snapshot.isAtBottom
            previous = snapshot
            return LazyAnchorAction.None
        }

        val geometryChanged = snapshot.contentAreaPx != prev.contentAreaPx ||
            snapshot.totalItemsCount != prev.totalItemsCount
        val sameFirstKey = prev.firstVisibleKey != null && snapshot.firstVisibleKey == prev.firstVisibleKey
        val movedBackward = if (sameFirstKey) {
            snapshot.firstVisibleScrollOffset < prev.firstVisibleScrollOffset
        } else {
            snapshot.firstVisibleIndex < prev.firstVisibleIndex ||
                (snapshot.firstVisibleIndex == prev.firstVisibleIndex &&
                    snapshot.firstVisibleScrollOffset < prev.firstVisibleScrollOffset)
        }
        val movedForward = if (sameFirstKey) {
            snapshot.firstVisibleScrollOffset > prev.firstVisibleScrollOffset
        } else {
            snapshot.firstVisibleIndex > prev.firstVisibleIndex ||
                (snapshot.firstVisibleIndex == prev.firstVisibleIndex &&
                    snapshot.firstVisibleScrollOffset > prev.firstVisibleScrollOffset)
        }

        if (pendingBottomFollow) {
            previous = snapshot
            if (snapshot.isAtBottom) {
                pendingBottomFollow = false
                anchoredAtBottom = true
                passivelyClampedToBottom = false
                return LazyAnchorAction.None
            }
            if (movedBackward) {
                pendingBottomFollow = false
                anchoredAtBottom = false
                return LazyAnchorAction.None
            }
            val stillTail = snapshot.lastVisibleIndex == snapshot.totalItemsCount - 1 &&
                (snapshot.tailGapPx ?: 0) > 1
            return if (stillTail || geometryChanged) {
                bottomJump(snapshot).also { pendingBottomFollow = it !is LazyAnchorAction.None }
            } else LazyAnchorAction.None
        }

        if (anchoredAtBottom) {
            if (snapshot.isAtBottom) {
                passivelyClampedToBottom = false
                previous = snapshot
                return LazyAnchorAction.None
            }
            if (movedBackward) {
                anchoredAtBottom = false
                passivelyClampedToBottom = false
                previous = snapshot
                return LazyAnchorAction.None
            }
            previous = snapshot
            return bottomJump(snapshot).also { pendingBottomFollow = it !is LazyAnchorAction.None }
        }

        if (!snapshot.isAtBottom) {
            passivelyClampedToBottom = false
            previous = snapshot
            return LazyAnchorAction.None
        }

        if (passivelyClampedToBottom) {
            val sameClampKey = clampKey != null && snapshot.firstVisibleKey == clampKey
            val departedClamp = !geometryChanged && (
                if (sameClampKey) snapshot.firstVisibleScrollOffset != clampOffset
                else snapshot.firstVisibleIndex != clampIndex || snapshot.firstVisibleScrollOffset != clampOffset
            )
            if (departedClamp) {
                passivelyClampedToBottom = false
                anchoredAtBottom = true
            } else {
                clampKey = snapshot.firstVisibleKey
                clampIndex = snapshot.firstVisibleIndex
                clampOffset = snapshot.firstVisibleScrollOffset
            }
            previous = snapshot
            return LazyAnchorAction.None
        }

        if (!movedForward) {
            passivelyClampedToBottom = true
            clampKey = snapshot.firstVisibleKey
            clampIndex = snapshot.firstVisibleIndex
            clampOffset = snapshot.firstVisibleScrollOffset
        } else {
            anchoredAtBottom = true
        }
        previous = snapshot
        return LazyAnchorAction.None
    }

    private fun bottomJump(snapshot: LazyAnchorSnapshot): LazyAnchorAction {
        if (snapshot.totalItemsCount <= 0 || !snapshot.canScrollForward) return LazyAnchorAction.None
        val lastIndex = snapshot.totalItemsCount - 1
        val lastSize = if (snapshot.lastVisibleIndex == lastIndex) snapshot.lastVisibleSizePx else null
        val offset = if (lastSize != null && lastSize > snapshot.contentAreaPx) {
            (lastSize - snapshot.contentAreaPx).coerceAtLeast(0)
        } else 0
        return LazyAnchorAction.JumpTo(lastIndex, offset)
    }
}

internal data class LaidOutFirstVisible(
    val index: Int,
    val scrollOffset: Int,
    val key: Any?,
)

internal fun laidOutFirstVisible(
    visibleItems: List<LazyListItemInfo>,
    mainAxisItemSpacing: Int,
): LaidOutFirstVisible {
    if (visibleItems.isEmpty()) return LaidOutFirstVisible(0, 0, null)
    val spacing = mainAxisItemSpacing.coerceAtLeast(0)
    val item = visibleItems.firstOrNull { it.offset >= 0 || it.offset + it.size + spacing > 0 } ?: visibleItems.last()
    return LaidOutFirstVisible(
        index = item.index,
        scrollOffset = (-item.offset).coerceAtLeast(0),
        key = item.key,
    )
}

private fun readLazyAnchorSnapshot(
    state: LazyListState,
    source: LazyScrollSource,
    orientation: Orientation,
    trackIntermediate: Boolean,
): LazyAnchorSnapshot {
    val info = state.layoutInfo
    val viewportPx = if (orientation == Orientation.Vertical) info.viewportSize.height else info.viewportSize.width
    val first = laidOutFirstVisible(info.visibleItemsInfo, info.mainAxisItemSpacing)
    val last = info.visibleItemsInfo.lastOrNull()
    val canScrollForward = state.canScrollForward
    val canScrollBackward = state.canScrollBackward
    val estOffset = if (trackIntermediate) source.offsetPxFor(first.index, first.scrollOffset) else 0f
    val estMax = if (trackIntermediate) source.maxOffsetPxFor(first.index, first.scrollOffset, canScrollForward) else 0f
    return LazyAnchorSnapshot(
        totalItemsCount = info.totalItemsCount,
        viewportPx = viewportPx,
        beforePaddingPx = info.beforeContentPadding,
        afterPaddingPx = info.afterContentPadding,
        firstVisibleIndex = first.index,
        firstVisibleScrollOffset = first.scrollOffset,
        lastVisibleIndex = last?.index,
        lastVisibleEndPx = last?.let { it.offset + it.size },
        lastVisibleSizePx = last?.size,
        canScrollForward = canScrollForward,
        canScrollBackward = canScrollBackward,
        isScrollInProgress = state.isScrollInProgress,
        estimatedOffsetPx = estOffset,
        estimatedMaxOffsetPx = estMax,
        firstVisibleKey = first.key,
    )
}

@Composable
internal fun rememberLazyScrollAnchor(
    state: LazyListState,
    source: LazyScrollSource,
    orientation: Orientation,
    anchors: ResolvedScrollAnchors,
) {
    val allowInitial = remember(state, orientation) { anchors.initialOffset != null }
    val visited = if (allowInitial) rememberSaveable(state, orientation) { mutableStateOf(false) } else null
    if (anchors.isEmpty) return
    val history = remember(state, orientation, visited) { LazyScrollAnchorHistory(visited) }
    val currentAnchors = rememberUpdatedState(anchors)
    LaunchedEffect(state, source, history) {
        snapshotFlow {
            val current = currentAnchors.value
            val sizeFraction = current.sizeChanges?.fraction(orientation)
            val trackIntermediate = sizeFraction != null && sizeFraction > 0f && sizeFraction < 1f
            readLazyAnchorSnapshot(state, source, orientation, trackIntermediate) to current
        }.collect { (snapshot, current) ->
            val action = history.step(
                snapshot = snapshot,
                initialFraction = current.initialOffset?.fraction(orientation),
                sizeChangesFraction = current.sizeChanges?.fraction(orientation),
            )
            when (action) {
                LazyAnchorAction.None -> Unit
                is LazyAnchorAction.JumpTo -> {
                    if (!state.isScrollInProgress) {
                        state.requestScrollToItem(action.index, action.scrollOffsetPx)
                    }
                }
                is LazyAnchorAction.ScrollToOffset -> {
                    if (!state.isScrollInProgress) {
                        val count = state.layoutInfo.totalItemsCount
                        if (count > 0) {
                            var lo = 0
                            var hi = count - 1
                            while (lo < hi) {
                                val mid = (lo + hi + 1) / 2
                                if (source.startOf(mid) <= action.targetOffsetPx) lo = mid else hi = mid - 1
                            }
                            val offset = (action.targetOffsetPx - source.startOf(lo)).roundToInt().coerceAtLeast(0)
                            state.requestScrollToItem(lo, offset)
                        }
                    }
                }
            }
        }
    }
}
